# ADR-0002: Resilience4j Aspect Ordering (`Retry` Outer, `CircuitBreaker` Inner) and Fail-Fast Fallback

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

`ExternalStockService.getStockPrice(String symbol)` calls a simulated unstable upstream provider and is annotated with both Resilience4j `@Retry(name = "stock-api")` and `@CircuitBreaker(name = "stock-api")`.

In `resilience4j-spring6` (`2.2.0`), default Spring AOP aspect orders (where lower `Ordered` values execute **outermost**) are:

- `RetryConfigurationProperties.retryAspectOrder = 2147483642` (`Integer.MAX_VALUE - 5`) — **Outer**
- `CircuitBreakerConfigurationProperties.circuitBreakerAspectOrder = 2147483643` (`Integer.MAX_VALUE - 4`) — **Inner**

Combining `@Retry` and `@CircuitBreaker` on the same method introduces two subtle failure modes if misconfigured:

1. **Fallback shadowing:** If `fallbackMethod` is declared on the *inner* `@CircuitBreaker`, any exception thrown by `getStockPrice` is caught and converted into a normal fallback return value by `CircuitBreakerAspect`. The *outer* `RetryAspect` never observes an exception and silently stops retrying.
2. **Retrying an open circuit:** If `fallbackMethod` is moved to the *outer* `@Retry` without ignoring `CallNotPermittedException`, requests arriving while the circuit is `OPEN` will sleep and retry `maxAttempts` times (3 attempts with `waitDuration: 1s`) before invoking the fallback, defeating fail-fast behavior.

## Decision

1. **Preserve Resilience4j's default aspect order** (`Retry` outer -> `CircuitBreaker` inner -> target method).
2. **Attach `fallbackMethod = "fallbackStockPrice"` exclusively to the outer `@Retry` annotation**, leaving `@CircuitBreaker(name = "stock-api")` without a fallback method so transient exceptions propagate to `RetryAspect`.
3. **Configure `ignoreExceptions` on `resilience4j.retry.instances.stock-api`** in `application.yml`:
   ```yaml
   resilience4j:
     retry:
       instances:
         stock-api:
           maxAttempts: 3
           waitDuration: 1s
           ignoreExceptions:
             - io.github.resilience4j.circuitbreaker.CallNotPermittedException
   ```

## Consequences

### Positive

- **Transient recovery actually works:** When the circuit is `CLOSED`, `Retry` executes up to 3 attempts (`waitDuration: 1s`) before falling back to `"Cache: <SYMBOL>: 100$"`.
- **True fail-fast when `OPEN`:** Once the failure rate reaches `50%` across the 6-call sliding window (`slidingWindowSize: 6`), `CircuitBreaker` transitions to `OPEN` and throws `CallNotPermittedException`. `Retry` immediately skips retries and routes straight to `fallbackStockPrice` with zero upstream invocations.
- **Deterministic verification:** Both retry recovery and open-circuit fail-fast are verified against real Spring AOP proxies in `ExternalStockServiceResilienceTest`.

### Trade-offs

- **Per-attempt circuit accounting:** Because `CircuitBreaker` is inside `Retry`, each retry attempt counts as an individual call in the circuit breaker's `slidingWindowSize: 6` window (two fully failing requests = 6 failed calls -> circuit opens). If an application requires counting one logical request as one circuit-breaker call instead, `circuitBreakerAspectOrder` would need to be overridden to execute outside `Retry`.
- **Static fallback payload:** `fallbackStockPrice` returns a static `"Cache: <SYMBOL>: 100$"` placeholder; integrating a real stale-while-revalidate Redis cache is planned in `ROADMAP.md`.
