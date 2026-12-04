package com.oguz.resilientstockservice.interceptor;

import com.oguz.resilientstockservice.service.RateLimiterService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {

    @Mock
    private RateLimiterService rateLimiterService;

    private RateLimitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new RateLimitInterceptor(rateLimiterService);
    }

    @Test
    void allowsRequestAndSetsRemainingHeaderWhenTokenAvailable() throws Exception {
        Bucket bucket = newInMemoryBucket(10);
        when(rateLimiterService.resolveBucket("client-a")).thenReturn(bucket);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/stocks/AAPL");
        request.addHeader("X-API-KEY", "client-a");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
        assertThat(response.getHeader("X-Rate-Limit-Remaining")).isEqualTo("9");
        verify(rateLimiterService).resolveBucket("client-a");
    }

    @Test
    void fallsBackToRemoteAddrWhenApiKeyHeaderMissingOrBlank() throws Exception {
        Bucket bucket = newInMemoryBucket(10);
        when(rateLimiterService.resolveBucket("10.0.0.42")).thenReturn(bucket);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/stocks/AAPL");
        request.addHeader("X-API-KEY", "   ");
        request.setRemoteAddr("10.0.0.42");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
        verify(rateLimiterService).resolveBucket("10.0.0.42");
    }

    @Test
    void rejectsRequestWith429AndPositiveRetryAfterWhenBucketExhausted() throws Exception {
        Bucket bucket = newInMemoryBucket(2);
        when(rateLimiterService.resolveBucket("client-b")).thenReturn(bucket);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/stocks/AAPL");
            req.addHeader("X-API-KEY", "client-b");
            MockHttpServletResponse res = new MockHttpServletResponse();
            assertThat(interceptor.preHandle(req, res, new Object())).isTrue();
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/stocks/AAPL");
        blockedReq.addHeader("X-API-KEY", "client-b");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(blockedReq, blockedRes, new Object());

        assertThat(allowed).isFalse();
        assertThat(blockedRes.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        String retryAfter = blockedRes.getHeader("X-Rate-Limit-Retry-After-Seconds");
        assertThat(retryAfter).isNotNull();
        assertThat(Long.parseLong(retryAfter)).isGreaterThanOrEqualTo(1L);
    }

    private Bucket newInMemoryBucket(long capacity) {
        Bandwidth limit = Bandwidth.classic(capacity, Refill.greedy(capacity, Duration.ofMinutes(1)));
        return Bucket.builder().addLimit(limit).build();
    }
}
