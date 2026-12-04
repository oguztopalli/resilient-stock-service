package com.oguz.resilientstockservice.service;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimiterServiceTest {

    @Mock
    private ProxyManager<String> proxyManager;

    @Test
    @SuppressWarnings("unchecked")
    void namespacesKeyAndBuildsTenRequestsPerMinuteBucketConfiguration() {
        RemoteBucketBuilder<String> builder = mock(RemoteBucketBuilder.class);
        BucketProxy bucketProxy = mock(BucketProxy.class);

        when(proxyManager.builder()).thenReturn(builder);
        when(builder.build(eq("rate_limit:partner-1"), any(Supplier.class))).thenReturn(bucketProxy);

        RateLimiterService service = new RateLimiterService(proxyManager);
        Bucket resolved = service.resolveBucket("partner-1");

        assertThat(resolved).isSameAs(bucketProxy);

        ArgumentCaptor<Supplier<BucketConfiguration>> captor = ArgumentCaptor.forClass(Supplier.class);
        verify(builder).build(eq("rate_limit:partner-1"), captor.capture());

        BucketConfiguration config = captor.getValue().get();
        Bandwidth[] bandwidths = config.getBandwidths();
        assertThat(bandwidths).hasSize(1);
        assertThat(bandwidths[0].getCapacity()).isEqualTo(10L);
        assertThat(bandwidths[0].getRefillTokens()).isEqualTo(10L);
        assertThat(bandwidths[0].getRefillPeriodNanos()).isEqualTo(Duration.ofMinutes(1).toNanos());
    }

    @Test
    void configuredBucketAllowsExactlyTenConcurrentRequestsBeforeThrottling() throws Exception {
        RateLimiterService service = new RateLimiterService(proxyManager);
        BucketConfiguration config = service.createBucketConfiguration();
        Bucket bucket = Bucket.builder().addLimit(config.getBandwidths()[0]).build();

        int totalThreads = 20;
        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < totalThreads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    if (bucket.tryConsume(1)) {
                        allowed.incrementAndGet();
                    } else {
                        rejected.incrementAndGet();
                    }
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<?> future : futures) {
                future.get(5, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(allowed.get()).isEqualTo(10);
        assertThat(rejected.get()).isEqualTo(10);
    }
}
