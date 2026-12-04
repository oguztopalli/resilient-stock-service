# Security Policy

## Supported Versions

Security updates and dependency patches are maintained on the `main` branch:

| Branch / Version | Supported |
| --- | --- |
| `main` (`0.0.1-SNAPSHOT`) | Yes |

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub issues.

Instead, report vulnerabilities privately via **GitHub Security Advisories**:

1. Navigate to the repository's **Security** tab on GitHub: `https://github.com/oguztopalli/resilient-stock-service/security/advisories/new`.
2. Provide a clear description of the issue, affected files or dependencies, reproduction steps, and potential impact.

### Response Expectations

- **Acknowledgment:** Within 5 business days.
- **Triage & Fix Plan:** Within 14 days for confirmed vulnerabilities.
- **Disclosure:** Coordinated disclosure once a fix or mitigation is available on `main`.

## Scope Notice

This repository is a reference microservice demonstrating distributed resilience patterns (rate limiting, circuit breaker, retry, asynchronous Kafka messaging, and Zipkin tracing). Its default local `docker-compose.yml` and `application.yml` settings (such as unauthenticated Redis/Kafka listeners, `management.endpoint.health.show-details=always`, and `100%` trace sampling) are intentionally tuned for local inspection and demonstration. Before deploying any derived architecture to production, harden authentication, TLS, network boundaries, Actuator exposure, and secret management.
