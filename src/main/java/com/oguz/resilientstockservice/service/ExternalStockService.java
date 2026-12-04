package com.oguz.resilientstockservice.service;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalStockService {

    public static final String STOCK_UPDATES_TOPIC = "stock-updates";

    private final ObservationRegistry observationRegistry;
    private final KafkaTemplate<String, String> kafkaTemplate;

    /**
     * Fetches a simulated external stock quote protected by Resilience4j Retry (outer aspect)
     * and CircuitBreaker (inner aspect).
     *
     * <p>The fallback is declared on {@code @Retry} (outer) rather than on {@code @CircuitBreaker}
     * (inner) so that transient failures propagate out of the circuit breaker and are actually
     * retried up to {@code maxAttempts}. When the circuit is OPEN, {@code CallNotPermittedException}
     * is configured under {@code retry.ignoreExceptions} so the request fails fast directly into
     * {@link #fallbackStockPrice(String, Throwable)}.
     */
    @Retry(name = "stock-api", fallbackMethod = "fallbackStockPrice")
    @CircuitBreaker(name = "stock-api")
    public String getStockPrice(String symbol) {
        return Observation.createNotStarted("external-stock-service", observationRegistry)
                .observe(() -> {
                    log.info("Requesting external stock quote for symbol={}", symbol);
                    simulateLatency();
                    simulateFailure();

                    String result = symbol.toUpperCase() + ": " + (100 + nextPriceOffset()) + "$";

                    kafkaTemplate.send(STOCK_UPDATES_TOPIC, symbol, result);
                    log.info("Published stock update to Kafka topic={}: {}", STOCK_UPDATES_TOPIC, result);

                    return result;
                });
    }

    /**
     * Fallback invoked when all retry attempts are exhausted or when the circuit breaker is OPEN.
     */
    public String fallbackStockPrice(String symbol, Throwable t) {
        log.warn("Fallback triggered for symbol={}: {}", symbol, t.getMessage());
        return "Cache: " + symbol.toUpperCase() + ": 100$";
    }

    protected int nextPriceOffset() {
        return ThreadLocalRandom.current().nextInt(50);
    }

    protected void simulateFailure() {
        if (ThreadLocalRandom.current().nextInt(10) < 5) {
            throw new RuntimeException("External stock provider is unavailable");
        }
    }

    protected void simulateLatency() {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(500));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}