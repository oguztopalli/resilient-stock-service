# ADR-0003: Asynchronous Stock Event Decoupling with Apache Kafka and Zipkin Tracing

- **Status:** Accepted
- **Date:** 2026-01-19 (documented 2026-12-04)

## Context

After fetching a stock quote in `ExternalStockService`, downstream processing and persistence can take seconds (simulated as ~3 seconds total in `StockConsumer`). Performing that work synchronously inside the HTTP request thread would inflate tail latency, tie up Tomcat worker threads, and couple API availability to downstream persistence health.

At the same time, introducing asynchronous boundaries makes debugging failures and latency spikes harder unless request traces propagate and correlate cleanly across logs and spans.

## Decision

1. **Event-driven decoupling with Apache Kafka:**
   - `ExternalStockService` publishes each successful quote to the `stock-updates` Kafka topic using `KafkaTemplate<String, String>` keyed by stock symbol.
   - `StockConsumer` subscribes via `@KafkaListener(topics = "stock-updates", groupId = "stock-group")` and handles downstream processing asynchronously off the HTTP request thread.
   - Fallback responses (`"Cache: <SYMBOL>: 100$"`) are **not** published to Kafka so degraded cache placeholders do not pollute downstream consumers.
2. **Observability with Micrometer Observation, Brave, and Zipkin:**
   - `ExternalStockService` wraps upstream execution and event publishing in `Observation.createNotStarted("external-stock-service", observationRegistry)`.
   - `ObservationConfig` configures `Sampler.ALWAYS_SAMPLE` (paired with `management.tracing.sampling.probability: 1.0` and `management.zipkin.tracing.endpoint`), exporting spans to Zipkin on port `9411`.
   - `application.yml` embeds `%X{traceId:-}` and `%X{spanId:-}` into the Logback level pattern for log-to-trace correlation, and exposes Actuator `health`, `info`, and `metrics` (including Resilience4j circuit breaker and rate limiter health indicators).

## Consequences

### Positive

- **Low HTTP latency decoupled from downstream work:** Callers receive quotes without waiting for `StockConsumer`'s background processing.
- **End-to-end diagnostics:** Developers can inspect every HTTP call and `external-stock-service` span in Zipkin UI (`http://localhost:9411`) and correlate container logs by `traceId`.

### Trade-offs & Known Limitations

- **Simulated persistence in `StockConsumer`:** `StockConsumer` is annotated with `@Transactional` and includes a `"FAIL"` payload failure-injection hook to illustrate rollback semantics, but does **not** yet persist to a real relational database or configure Kafka producer transactions / Dead Letter Topics (DLTs).
- **Fire-and-forget publish:** `kafkaTemplate.send(...)` is not yet backed by a Transactional Outbox or broker acknowledgment error handler; if Kafka is unavailable during a live fetch, the async send failure is logged by Spring Kafka rather than retried durably.
- **100% trace sampling:** `Sampler.ALWAYS_SAMPLE` is ideal for local exploration and debugging, but production deployments should reduce sampling (e.g., `0.05`–`0.10`) to control tracing overhead.

These gaps are intentionally documented and tracked as open milestones in `ROADMAP.md`.
