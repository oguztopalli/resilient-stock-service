# ADR-0001: Distributed Token-Bucket Rate Limiting via Bucket4j, JCache, and Redisson

- **Status:** Accepted
- **Date:** 2026-01-19 (documented 2026-12-04)

## Context

`GET /api/stocks/{symbol}` protects an unreliable upstream stock provider and publishes successful quotes to Apache Kafka. In a horizontally scaled deployment with multiple application replicas, an in-memory rate limiter (such as a local `ConcurrentHashMap` or Resilience4j's local `RateLimiter`) allows each replica to grant the full quota independently, multiplying effective throughput by the replica count.

We need a distributed, atomic rate-limiting layer at the HTTP ingress boundary that:

1. Enforces consistent per-client quotas across all service instances.
2. Rejects excess traffic before invoking `ExternalStockService` (preserving downstream capacity and circuit-breaker health).
3. Returns actionable HTTP headers (`X-Rate-Limit-Remaining`, `X-Rate-Limit-Retry-After-Seconds`) so callers can back off cleanly.

## Decision

We implement distributed token-bucket rate limiting at the Spring MVC interceptor layer:

- **`WebConfig`** registers **`RateLimitInterceptor`** for all `/api/**` routes.
- **`RateLimitInterceptor`** extracts the caller key from the `X-API-KEY` request header, falling back to `request.getRemoteAddr()` when the header is absent or blank.
- **`RateLimiterService`** namespaces each key as `rate_limit:<apiKey>` and resolves a Bucket4j `Bucket` configured with `Bandwidth.classic(10, Refill.greedy(10, Duration.ofMinutes(1)))` (10 requests per minute).
- **`RedisConfig`** exposes a Bucket4j `ProxyManager<String>` backed by `JCacheProxyManager` over a JCache (`javax.cache`) `"rate-limit-cache"` instance powered by `RedissonClient` (`RedissonConfiguration.fromInstance(redissonClient)`).

When `tryConsumeAndReturnRemaining(1)` succeeds, the request proceeds with `X-Rate-Limit-Remaining`. When exhausted, the interceptor short-circuits with HTTP `429 Too Many Requests` and sets `X-Rate-Limit-Retry-After-Seconds` (rounded up to at least `1` second).

## Consequences

### Positive

- **Multi-instance consistency:** All replicas share token bucket state in Redis via Redisson, preventing per-pod quota multiplication.
- **Ingress protection:** Throttled requests never reach `StockController`, Resilience4j aspects, or Kafka producers.
- **Zero-infrastructure unit testing:** Because `RateLimiterService` and `RateLimitInterceptor` use constructor injection and Bucket4j's `Bucket` abstraction, behavior and concurrency limits are verified deterministically without a live Redis server.

### Trade-offs & Known Limitations

- **Redis latency on hot path:** Every `/api/**` request incurs a round trip to Redis to atomically check and decrement tokens.
- **Fail-closed on Redis outage:** If Redis becomes unreachable, `RateLimiterService.resolveBucket` fails the request rather than degrading to a local fallback limiter (fail-open vs. fail-closed configurability is tracked in `ROADMAP.md`).
- **Static quota and direct IP fallback:** Quotas are currently fixed at `10 req/min` in code rather than externalized via `@ConfigurationProperties`, and IP fallback uses `request.getRemoteAddr()` without trusted reverse-proxy (`X-Forwarded-For`) handling.
