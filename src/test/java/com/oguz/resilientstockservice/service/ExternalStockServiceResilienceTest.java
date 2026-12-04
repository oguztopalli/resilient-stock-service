package com.oguz.resilientstockservice.service;

import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "resilience4j.retry.instances.stock-api.waitDuration=10ms"
})
class ExternalStockServiceResilienceTest {

    @MockitoBean
    private RedissonClient redissonClient;

    @MockitoBean
    private ProxyManager<String> proxyManager;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ExternalStockService externalStockService;

    @Autowired
    private ControllableExternalStockService controllableService;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void setUp() {
        circuitBreakerRegistry.circuitBreaker("stock-api").reset();
        controllableService.resetState();
        reset(kafkaTemplate);
    }

    @Test
    void retriesTransientFailuresAndPublishesToKafkaOnSuccess() {
        controllableService.failFirstAttempts(2);

        String price = externalStockService.getStockPrice("aapl");

        assertThat(price).isEqualTo("AAPL: 125$");
        assertThat(controllableService.getAttempts()).isEqualTo(3);
        verify(kafkaTemplate).send(eq(ExternalStockService.STOCK_UPDATES_TOPIC), eq("aapl"), eq("AAPL: 125$"));
    }

    @Test
    void returnsFallbackWhenAllRetryAttemptsAreExhausted() {
        controllableService.failFirstAttempts(Integer.MAX_VALUE);

        String price = externalStockService.getStockPrice("tsla");

        assertThat(price).isEqualTo("Cache: TSLA: 100$");
        assertThat(controllableService.getAttempts()).isEqualTo(3);
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void opensCircuitBreakerAfterFailureThresholdAndFailsFastWithoutRetrying() {
        controllableService.failFirstAttempts(Integer.MAX_VALUE);

        // Two requests * 3 retry attempts = 6 failed calls, matching slidingWindowSize=6
        assertThat(externalStockService.getStockPrice("msft")).isEqualTo("Cache: MSFT: 100$");
        assertThat(externalStockService.getStockPrice("msft")).isEqualTo("Cache: MSFT: 100$");

        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker("stock-api");
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Reset attempt counter and verify next request fails fast without invoking upstream or retrying
        controllableService.resetAttempts();
        String fastFallback = externalStockService.getStockPrice("msft");

        assertThat(fastFallback).isEqualTo("Cache: MSFT: 100$");
        assertThat(controllableService.getAttempts()).isZero();
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        ControllableExternalStockService controllableExternalStockService(
                ObservationRegistry observationRegistry,
                KafkaTemplate<String, String> kafkaTemplate) {
            return new ControllableExternalStockService(observationRegistry, kafkaTemplate);
        }
    }

    static class ControllableExternalStockService extends ExternalStockService {

        private final AtomicInteger attempts = new AtomicInteger();
        private final AtomicInteger failuresRemaining = new AtomicInteger();

        ControllableExternalStockService(
                ObservationRegistry observationRegistry,
                KafkaTemplate<String, String> kafkaTemplate) {
            super(observationRegistry, kafkaTemplate);
        }

        void failFirstAttempts(int count) {
            this.failuresRemaining.set(count);
        }

        void resetState() {
            this.attempts.set(0);
            this.failuresRemaining.set(0);
        }

        void resetAttempts() {
            this.attempts.set(0);
        }

        int getAttempts() {
            return this.attempts.get();
        }

        @Override
        protected int nextPriceOffset() {
            return 25;
        }

        @Override
        protected void simulateLatency() {
            // Skip artificial sleep in automated tests
        }

        @Override
        protected void simulateFailure() {
            attempts.incrementAndGet();
            if (failuresRemaining.getAndDecrement() > 0) {
                throw new RuntimeException("Simulated upstream failure");
            }
        }
    }
}
