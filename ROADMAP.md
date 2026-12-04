# Roadmap

This roadmap tracks concrete, unimplemented milestones to evolve `resilient-stock-service` from a runnable resilience reference architecture into a comprehensive, production-grade Spring Boot fault-tolerance testbed.

Items listed below are **planned** and **not yet implemented** in the codebase.

---

## Milestone 1: Reproducible Integration & Chaos Testing

- [ ] **Testcontainers Integration Suite:** Add an optional integration test profile (`*IT.java` via `maven-failsafe-plugin`) spinning up real Redis and Apache Kafka containers to verify end-to-end Bucket4j-Redisson persistence and Kafka producer-to-consumer delivery in CI.
- [ ] **Fault-Injection / Chaos Scenarios:** Integrate [Toxiproxy](https://github.com/Shopify/toxiproxy) (or deterministic fault-injection endpoints) to simulate upstream latency spikes, TCP resets, Redis outages, and Kafka broker disconnects, with documented expected behaviors.
- [ ] **Configurable Fail-Open / Fail-Closed Rate Limiting:** Allow toggling how `RateLimitInterceptor` behaves when Redis is unreachable (degrade gracefully vs. reject with `503 Service Unavailable`).

## Milestone 2: Real Persistence, Outbox Pattern & Dead Letter Topics

- [ ] **Relational Persistence Layer:** Replace the simulated persistence logic in `StockConsumer` with PostgreSQL, Spring Data JPA, and Flyway migrations so `@Transactional` backs real database commits and rollbacks.
- [ ] **Kafka Dead Letter Topic (DLT) & Idempotency:** Configure Spring Kafka `DefaultErrorHandler` with exponential backoff and a `stock-updates.DLT` topic, plus an idempotency table/key check to handle at-least-once redelivery safely.
- [ ] **Transactional Outbox Pattern:** Eliminate dual-write risk between quote fetches/persistence and Kafka publishing using an outbox table or CDC relay.

## Milestone 3: Expanded Resilience Policies & Configuration Ergonomics

- [ ] **Bulkhead & TimeLimiter Policies:** Add Resilience4j `@Bulkhead` (semaphore/thread-pool isolation) and `@TimeLimiter` to bound concurrency and slow-call tail latency independently of `@CircuitBreaker` and `@Retry`.
- [ ] **Stale-While-Revalidate Fallback Cache:** Replace the static `"Cache: <SYMBOL>: 100$"` fallback in `ExternalStockService` with last-known-good quotes cached in Redis with TTL metadata.
- [ ] **Externalized Multi-Tier Rate Limits:** Move the hardcoded `10 req/min` quota in `RateLimiterService` into typed `@ConfigurationProperties` supporting per-plan API key tiers and trusted reverse-proxy IP resolution (`X-Forwarded-For`).

## Milestone 4: Observability Dashboards & Load-Testing Benchmarks

- [ ] **Prometheus & Grafana Stack:** Add `micrometer-registry-prometheus`, expose `/actuator/prometheus`, and ship a pre-provisioned Grafana dashboard in `docker-compose.yml` visualizing circuit breaker states, retry counts, Bucket4j `429` rates, and Kafka consumer lag.
- [ ] **Reproducible `k6` Load-Test Scripts:** Add versioned `k6` scenarios under `load-tests/` exercising rate-limit bursts, circuit-breaker trip/recovery cycles, and sustained throughput, accompanied by reproducible benchmark reports.
- [ ] **OpenAPI / Swagger Documentation:** Add `springdoc-openapi` and structured JSON DTO responses (versioned under `/api/v2/stocks/{symbol}` to preserve backward compatibility).

## Milestone 5: Cloud-Native Deployment & Maintenance

- [ ] **Kubernetes & Helm Chart:** Provide a sample Helm chart with liveness/readiness probes wired to Spring Boot Actuator, PodDisruptionBudget, and HPA examples.
- [ ] **Dependency & Runtime Maintenance:** Migrate Compose Kafka setup from Zookeeper mode to KRaft mode (`confluentinc/cp-kafka` KRaft), evaluate Spring Boot 4 / Java 21+ LTS upgrade paths, and enable automated dependency vulnerability scanning (Dependabot / OWASP).

---

Want to help build one of these milestones? Open or claim an issue and see [CONTRIBUTING.md](CONTRIBUTING.md).
