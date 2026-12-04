package com.oguz.resilientstockservice.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockConsumerTest {

    private final StockConsumer consumer = new StockConsumer() {
        @Override
        protected void sleepMillis(long millis) {
            // Skip simulated sleep in unit tests
        }
    };

    @Test
    void consumesValidStockUpdateSuccessfully() {
        assertThatCode(() -> consumer.consumeMessage("AAPL: 120$"))
                .doesNotThrowAnyException();
    }

    @Test
    void throwsRuntimeExceptionOnSimulatedFailurePayload() {
        assertThatThrownBy(() -> consumer.consumeMessage("FAIL: 100$"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated database write failure");
    }
}
