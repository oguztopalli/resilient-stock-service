# Contributing to Resilient Stock Service

Thank you for considering a contribution to `resilient-stock-service`. Contributions that improve resilience patterns, test coverage, observability, documentation, or reproducibility are welcome.

## Prerequisites

- **Java 17+** (project compiles targeting Java 17)
- **Maven** (or the included `./mvnw` / `mvnw.cmd` wrapper)
- **Docker** and **Docker Compose** (for running Redis, Apache Kafka, Zookeeper, and Zipkin locally)

## Local Development Setup

### 1. Fork and Clone

```bash
git clone https://github.com/<your-username>/resilient-stock-service.git
cd resilient-stock-service
```

### 2. Run the Automated Test Suite

The unit, WebMvc slice, and Resilience4j Spring AOP tests are self-contained and do **not** require Docker services to be running:

```bash
./mvnw test
```

To run the full Maven verification lifecycle (compile, test, package):

```bash
./mvnw verify
```

### 3. Run the Full Local Infrastructure Stack

To run the service against live Redis, Apache Kafka, Zookeeper, and Zipkin instances:

```bash
# Option A: Build and start everything via Docker Compose
docker compose up -d --build

# Option B: Start only infrastructure in Docker, then run Spring Boot locally
docker compose up -d zookeeper kafka redis zipkin
./mvnw spring-boot:run
```

Stop containers when finished:

```bash
docker compose down
```

## Making Changes

### Branch Naming

Create a focused branch from `main`:

- `feat/<short-description>` for new features or resilience patterns
- `fix/<short-description>` for bug fixes
- `docs/<short-description>` for documentation and ADR updates
- `test/<short-description>` for test improvements

### Commit Messages

Follow [Conventional Commits](https://www.conventionalcommits.org/):

- `feat(resilience): add bulkhead policy for stock provider`
- `fix(rate-limit): round Retry-After header up to whole seconds`
- `test(circuit-breaker): verify half-open recovery transition`
- `docs(adr): document Resilience4j aspect execution order`

### Engineering Guidelines

- **Keep changes scoped:** One logical change per pull request.
- **Test resilience behavior deterministically:** Avoid flaky `Thread.sleep`-dependent assertions in unit tests; use controllable hooks or test property overrides (`waitDuration=10ms`).
- **Document architectural trade-offs:** If a PR introduces or changes a distributed-systems pattern (e.g., locking, outbox, DLQ, rate limiting), add or update an Architecture Decision Record under `docs/adr/`.
- **Do not commit secrets:** Never hardcode credentials, tokens, or environment-specific secrets.

## Opening a Pull Request

1. Ensure `./mvnw verify` passes locally.
2. Rebase on the latest `main` branch if needed.
3. Open a pull request using the PR template and link any relevant issue.
4. Respond to review feedback and ensure all GitHub Actions CI checks pass.

## Code of Conduct

All contributors are expected to follow our [Code of Conduct](CODE_OF_CONDUCT.md).
