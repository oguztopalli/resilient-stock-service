# Resilient Stock Service

[![CI](https://github.com/oguztopalli/resilient-stock-service/actions/workflows/ci.yml/badge.svg)](https://github.com/oguztopalli/resilient-stock-service/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-17-orange.svg)](pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.9-brightgreen.svg)](pom.xml)

A cohesive, runnable **Java 17 / Spring Boot 3.5.9** microservice reference architecture demonstrating how distributed-systems resilience patterns compose together under failure and burst traffic.

Most Java/Spring Boot tutorials isolate a single library in a toy snippet—a standalone Resilience4j demo, a local-only rate limiter, or an untraceable Kafka listener—leaving engineers to discover integration pitfalls in production (such as inner `@CircuitBreaker` fallbacks silently disabling outer `@Retry` loops, or local rate limiters breaking under horizontal scaling). **Resilient Stock Service** wires **distributed token-bucket rate limiting (Bucket4j + Redisson/Redis)**, **properly ordered Resilience4j Retry + Circuit Breaker policies**, **asynchronous Apache Kafka decoupling**, and **Micrometer/Brave/Zipkin distributed tracing** into one tested, containerized stack you can inspect, break, and extend locally.

---

## Architecture Overview

```mermaid
flowchart LR
    Client["HTTP Client"] -->|"GET /api/stocks/{symbol}\n(optional X-API-KEY)"| Interceptor["RateLimitInterceptor\n(WebConfig: /api/**)"]
    Interceptor -->|"resolveBucket()\n10 req/min"| RateSvc["RateLimiterService"]
    RateSvc -->|"JCacheProxyManager\n(rate-limit-cache)"| Redis[("Redis 7.2\n(via Redisson)")]
    Interceptor -->|"429 Too Many Requests\n+ Retry-After"| Client
    Interceptor -->|"Allowed\n+ X-Rate-Limit-Remaining"| Controller["StockController"]
    Controller --> Service["ExternalStockService\n@Retry (outer) -> @CircuitBreaker (inner)"]
    Service -->|"Success: stock-updates"| Kafka[("Apache Kafka 7.5\n+ Zookeeper")]
    Kafka -->|"groupId: stock-group"| Consumer["StockConsumer\n(@KafkaListener)"]
    Service -.->|"Micrometer Observation\n(external-stock-service)"| Zipkin["Zipkin 3.4\n(:9411)"]
```

### Request & Failure-Handling Flow

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant RL as RateLimitInterceptor
    participant R as Redis (Bucket4j)
    participant S as ExternalStockService
    participant K as Kafka (stock-updates)
    participant KC as StockConsumer

    C->>RL: GET /api/stocks/AAPL (X-API-KEY)
    RL->>R: tryConsumeAndReturnRemaining(1)
    alt Quota exhausted (0 tokens)
        RL-->>C: 429 Too Many Requests + X-Rate-Limit-Retry-After-Seconds
    else Token consumed
        RL->>S: getStockPrice("AAPL") [X-Rate-Limit-Remaining]
        Note over S: Outer @Retry (maxAttempts=3, wait=1s)<br/>ignores CallNotPermittedException
        Note over S: Inner @CircuitBreaker (window=6, threshold=50%)
        alt Circuit CLOSED & attempt succeeds (1..3)
            S->>K: send("stock-updates", "AAPL", "AAPL: <price>$")
            S-->>C: 200 OK ("AAPL: <price>$")
            K-->>KC: Async consumeMessage()
        else Retries exhausted OR Circuit OPEN (fail-fast)
            Note over S: fallbackStockPrice() (no Kafka publish)
            S-->>C: 200 OK ("Cache: AAPL: 100$")
        end
    end
```

---

## Implemented Resilience Patterns

| Pattern | Implementation | Behavior & Configuration |
| --- | --- | --- |
| **Distributed Rate Limiting** | [`RateLimitInterceptor`](src/main/java/com/oguz/resilientstockservice/interceptor/RateLimitInterceptor.java), [`RateLimiterService`](src/main/java/com/oguz/resilientstockservice/service/RateLimiterService.java), [`RedisConfig`](src/main/java/com/oguz/resilientstockservice/config/RedisConfig.java) | Token bucket (`10 requests / minute`, greedy refill) per `X-API-KEY` header (or client IP fallback), stored in Redis via Redisson JCache (`rate-limit-cache`). Returns `X-Rate-Limit-Remaining` or `429` + `X-Rate-Limit-Retry-After-Seconds`. |
| **Retry + Circuit Breaker + Fallback** | [`ExternalStockService`](src/main/java/com/oguz/resilientstockservice/service/ExternalStockService.java), [`application.yml`](src/main/resources/application.yml) | Outer `@Retry(name = "stock-api", fallbackMethod = "fallbackStockPrice")` (`maxAttempts: 3`, `waitDuration: 1s`, ignores `CallNotPermittedException`) wrapping inner `@CircuitBreaker(name = "stock-api")` (`slidingWindowSize: 6`, `failureRateThreshold: 50%`, `waitDurationInOpenState: 10s`, `permittedNumberOfCallsInHalfOpenState: 3`). |
| **Asynchronous Messaging** | [`ExternalStockService`](src/main/java/com/oguz/resilientstockservice/service/ExternalStockService.java), [`StockConsumer`](src/main/java/com/oguz/resilientstockservice/service/StockConsumer.java) | Publishes live quotes to Kafka topic `stock-updates`; consumed asynchronously by `StockConsumer` (`groupId: stock-group`) off the HTTP thread. |
| **Observability & Tracing** | [`ObservationConfig`](src/main/java/com/oguz/resilientstockservice/config/ObservationConfig.java), [`application.yml`](src/main/resources/application.yml) | Micrometer Observation span (`external-stock-service`), Brave Zipkin export (`100%` local sampling), MDC `traceId`/`spanId` log correlation, and Actuator `/actuator/health` (with circuit breaker details) + `/actuator/metrics`. |

> **Scope transparency:** `StockConsumer` currently simulates downstream database latency and failure (`"FAIL"` payload hook) rather than persisting to a relational database, and `fallbackStockPrice` returns a static `"Cache: <SYMBOL>: 100$"` placeholder. Real PostgreSQL persistence, Kafka Dead Letter Topics, Bulkhead/TimeLimiter policies, and chaos/load tests are tracked in [ROADMAP.md](ROADMAP.md).

---

## Tech Stack

All versions below are verified directly against [`pom.xml`](pom.xml) and [`docker-compose.yml`](docker-compose.yml):

| Layer | Technology | Exact Version |
| --- | --- | --- |
| Language / Runtime | Java (Eclipse Temurin) | `17` |
| Application Framework | Spring Boot | `3.5.9` |
| Cloud / Resilience BOM | Spring Cloud (`spring-cloud-dependencies`) | `2025.0.1` |
| Fault Tolerance | Resilience4j (`resilience4j-spring-boot3`) | `2.2.0` |
| Distributed Rate Limiting | Bucket4j (`bucket4j-jcache`) + JCache (`cache-api`) | `8.3.0` / `1.1.1` |
| Redis Client / JCache Provider | Redisson (`redisson-spring-boot-starter`) | `3.23.1` |
| Messaging | Spring for Apache Kafka (`spring-kafka`) | `3.3.11` (Spring Boot managed) |
| Observability & Tracing | Micrometer (`1.15.7`) + Brave Bridge (`1.5.7`) + Zipkin Reporter | Spring Boot `3.5.9` managed |
| Local Infrastructure (Compose) | Confluent Kafka & Zookeeper `7.5.0`, Redis `7.2-alpine`, Zipkin `3.4` | Defined in [`docker-compose.yml`](docker-compose.yml) |
| Build Tool | Apache Maven (Maven Wrapper `3.9.12`) | `./mvnw` |

---

## Quickstart

### Prerequisites

- **Java 17+** (for running Maven locally)
- **Docker** and **Docker Compose** (for running Redis, Kafka, Zookeeper, and Zipkin)

### 1. Run Automated Tests (No Docker Required)

The test suite verifies Spring context wiring, Resilience4j Retry/CircuitBreaker AOP behavior (including open-circuit fail-fast), Bucket4j concurrency and interceptor headers, WebMvc routing, and Kafka consumer error propagation without needing external containers:

```bash
./mvnw verify
```

### 2. Run the Full Stack with Docker Compose

The multi-stage [`Dockerfile`](Dockerfile) builds the executable JAR inside the container and starts the app alongside Kafka, Zookeeper, Redis, and Zipkin (with health checks for Redis and Kafka):

```bash
git clone https://github.com/oguztopalli/resilient-stock-service.git
cd resilient-stock-service
docker compose up -d --build
```

Verify containers are healthy:

```bash
docker compose ps
```

*(Alternative for IDE development: run `docker compose up -d zookeeper kafka redis zipkin`, then run `./mvnw spring-boot:run`.)*

---

## Runnable API & Resilience Scenarios

### 1. Fetch a Stock Quote (and Trigger Retry / Circuit Breaker / Kafka)

```bash
curl -i -H "X-API-KEY: demo-client" http://localhost:8080/api/stocks/AAPL
```

- **Live response (50% simulated upstream success per attempt, up to 3 retry attempts):**
  ```text
  HTTP/1.1 200
  X-Rate-Limit-Remaining: 9

  AAPL: 134$
  ```
- **Fallback response (all 3 retries failed or circuit breaker is `OPEN`):**
  ```text
  HTTP/1.1 200
  X-Rate-Limit-Remaining: 8

  Cache: AAPL: 100$
  ```

### 2. Trigger Distributed Rate Limiting (`429 Too Many Requests`)

Send 12 consecutive requests with the same `X-API-KEY` (the 11th and 12th requests exceed the `10 req/min` bucket):

```bash
for i in $(seq 1 12); do
  echo "Request #$i:"
  curl -s -o /dev/null -w "HTTP %{http_code}\n" -H "X-API-KEY: burst-test" http://localhost:8080/api/stocks/AAPL
done
```

Throttled responses include `X-Rate-Limit-Retry-After-Seconds` and return `HTTP 429`.

### 3. Inspect Circuit Breaker State & Metrics via Actuator

```bash
curl -s http://localhost:8080/actuator/health | jq .
curl -s http://localhost:8080/actuator/metrics/resilience4j.circuitbreaker.state | jq .
```

### 4. Inspect Async Kafka Consumption & Distributed Traces

- **Application & Kafka consumer logs (with `traceId` and `spanId`):**
  ```bash
  docker logs -f stock-service
  ```
- **Zipkin UI:** Open `http://localhost:9411` and search for service `resilient-stock-service` / span `external-stock-service`.

---

## Architecture Decision Records & Project Docs

- [ADR-0001: Distributed Token-Bucket Rate Limiting via Bucket4j, JCache, and Redisson](docs/adr/0001-distributed-rate-limiting-bucket4j-redisson.md)
- [ADR-0002: Resilience4j Aspect Ordering (`Retry` Outer, `CircuitBreaker` Inner) and Fail-Fast Fallback](docs/adr/0002-resilience4j-retry-circuit-breaker-ordering.md)
- [ADR-0003: Asynchronous Stock Event Decoupling with Apache Kafka and Zipkin Tracing](docs/adr/0003-async-kafka-decoupling-and-observability.md)
- [Roadmap](ROADMAP.md) — planned milestones (Testcontainers, Chaos/Toxiproxy, PostgreSQL + Outbox + DLT, Prometheus/Grafana, k6 benchmarks)
- [Contributing Guide](CONTRIBUTING.md) | [Security Policy](SECURITY.md) | [Code of Conduct](CODE_OF_CONDUCT.md)

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE).

## Maintainer

**Oğuz Topallı** — [GitHub](https://github.com/oguztopalli) | [LinkedIn](https://www.linkedin.com/in/oguztopalli/)