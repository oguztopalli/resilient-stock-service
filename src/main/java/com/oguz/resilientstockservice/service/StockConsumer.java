package com.oguz.resilientstockservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asynchronous Kafka consumer for {@code stock-updates} events.
 *
 * <p>Note: Database persistence is currently simulated with sleep/logging hooks to keep
 * the local reference stack lightweight. Adding a real relational persistence layer,
 * Dead Letter Topic (DLT), and idempotent consumption is tracked in {@code ROADMAP.md}.
 */
@Slf4j
@Service
public class StockConsumer {

    @KafkaListener(topics = ExternalStockService.STOCK_UPDATES_TOPIC, groupId = "stock-group")
    @Transactional
    public void consumeMessage(String message) {
        log.info("Kafka consumer received stock update: {}", message);

        // Runs asynchronously off the HTTP request thread
        processMessageInBackground(message);

        log.info("Starting simulated persistence transaction for message: {}", message);
        processMessageInDB(message);
        log.info("Completed simulated persistence transaction for message: {}", message);
    }

    private void processMessageInDB(String msg) {
        log.info("Writing stock update to simulated persistence layer: {}", msg);

        // Failure injection hook for testing rollback/error handling paths
        if (msg != null && msg.contains("FAIL")) {
            throw new RuntimeException("Simulated database write failure for payload: " + msg);
        }

        sleepMillis(1000);
    }

    private void processMessageInBackground(String msg) {
        sleepMillis(2000);
        log.info("Finished background processing for stock update: {}", msg);
    }

    protected void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
