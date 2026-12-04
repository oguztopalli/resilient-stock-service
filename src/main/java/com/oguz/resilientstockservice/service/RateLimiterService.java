package com.oguz.resilientstockservice.service;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.Refill;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class RateLimiterService {

    static final long REQUESTS_PER_MINUTE = 10L;

    private final ProxyManager<String> proxyManager;

    public Bucket resolveBucket(String apiKey) {
        String key = "rate_limit:" + apiKey;
        return proxyManager.builder().build(key, this::createBucketConfiguration);
    }

    BucketConfiguration createBucketConfiguration() {
        Bandwidth limit = Bandwidth.classic(
                REQUESTS_PER_MINUTE,
                Refill.greedy(REQUESTS_PER_MINUTE, Duration.ofMinutes(1))
        );

        return BucketConfiguration.builder()
                .addLimit(limit)
                .build();
    }
}