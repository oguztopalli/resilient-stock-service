package com.oguz.resilientstockservice.controller;

import com.oguz.resilientstockservice.config.WebConfig;
import com.oguz.resilientstockservice.interceptor.RateLimitInterceptor;
import com.oguz.resilientstockservice.service.ExternalStockService;
import com.oguz.resilientstockservice.service.RateLimiterService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StockController.class)
@Import({WebConfig.class, RateLimitInterceptor.class})
class StockControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExternalStockService externalStockService;

    @MockitoBean
    private RateLimiterService rateLimiterService;

    @Test
    void returnsStockPriceAndRateLimitHeaderWhenAllowed() throws Exception {
        Bucket bucket = Bucket.builder()
                .addLimit(Bandwidth.classic(10, Refill.greedy(10, Duration.ofMinutes(1))))
                .build();
        when(rateLimiterService.resolveBucket("test-key")).thenReturn(bucket);
        when(externalStockService.getStockPrice("AAPL")).thenReturn("AAPL: 142$");

        mockMvc.perform(get("/api/stocks/AAPL").header("X-API-KEY", "test-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "9"))
                .andExpect(content().string("AAPL: 142$"));

        verify(externalStockService).getStockPrice("AAPL");
    }

    @Test
    void shortCircuitsWith429BeforeInvokingServiceWhenRateLimited() throws Exception {
        Bucket bucket = Bucket.builder()
                .addLimit(Bandwidth.classic(1, Refill.greedy(1, Duration.ofMinutes(1))))
                .build();
        bucket.tryConsume(1); // exhaust bucket
        when(rateLimiterService.resolveBucket("exhausted-key")).thenReturn(bucket);

        mockMvc.perform(get("/api/stocks/AAPL").header("X-API-KEY", "exhausted-key"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("X-Rate-Limit-Retry-After-Seconds"));

        verify(externalStockService, never()).getStockPrice("AAPL");
    }
}
