# Intelligent Warehouse Slotting Optimization System

A bachelor's degree web application for recommending suitable storage locations for incoming warehouse batches. Hard constraints exclude invalid locations; multi-criteria ranking considers distance, demand, remaining shelf life and volume fit. The system explains recommendations rather than promising a globally optimal warehouse layout.

## Main features

- JWT authentication and five application roles ([RBAC](docs/rbac.md)).
- Warehouse structure and product catalog management, CSV imports with progress and validation feedback.
- Batch registration, pending putaway, placement confirmation with mandatory override reason and movement history.
- ABC/XYZ classification and optional demand forecasting.
- Three ranking strategies: Nearest Feasible (B1), Pick Frequency (B2) and Weighted Score (W1 by default in the active weighted profile).
- Explainable scores, capacity projections and transactional checks before placement.
- Reproducible simulation and strategy comparison using common scenarios, seeds and KPI definitions.
- Automated tests, OpenAPI validation, deployment automation and observability.

## Technology stack

| Area | Technology |
| --- | --- |
| Backend | Java 25, Spring Boot 3.5.7, Maven, Spring MVC, Spring Security, JPA/Hibernate |
| Persistence | PostgreSQL 17, Flyway V1–V9 |
| Frontend | React 19, TypeScript 5.9, Vite 6, React Router 7, TanStack Query 5, Zod 4 |
| API | REST JSON, OpenAPI 3.0.3, Swagger UI, Bearer JWT |
| Testing | JUnit, Mockito, MockMvc, JaCoCo, Vitest, Playwright, axe |
| Infrastructure | Docker Compose, GitHub Actions, GHCR, AWS EC2 |
| Observability | Micrometer, Prometheus, Grafana, Loki, Alloy, Alertmanager, OpenTelemetry, Tempo |
| Caching | Spring Cache and Caffeine (in-process) |

## Architecture

```mermaid
flowchart LR
  UI[React SPA] --> N[Nginx API proxy]
  N --> API[Spring Boot REST API]
  API --> S[Business services and ranking strategies]
  S --> DB[(PostgreSQL)]
  S --> C[Caffeine configuration cache]
  API --> O[Metrics, logs and traces]
  O --> G[Monitoring stack]
```

See [backend](docs/architecture/backend-architecture.md), [frontend](docs/architecture/frontend-architecture.md) and [recommendation engine](docs/architecture/recommendation-engine.md). The diagram shows the containerized application; local Vite development proxies directly to Spring Boot.

| Directory | Purpose |
| --- | --- |
| `backend/` | Application, migrations and backend tests |
| `frontend/` | User interface and frontend tests |
| `database/` | Local demo fixtures and database utilities |
| `docker/` | Isolated deployment and performance validation |
| `monitoring/` | Observability configuration |
| `docs/` | Documentation, research and verification evidence |

## Quick start

Install Docker Engine with Compose v2.24 or newer (or Docker Desktop in Linux container mode). From the repository root, copy [.env.example](.env.example) to `.env` **only on a fresh installation**. Replace example database passwords, preserve the role names and set a random Base64 JWT secret with at least 32 decoded bytes. Set `IMAGE_TAG` to the release version or commit SHA. Keep existing credentials and volumes when updating.

See [environment preparation](docs/development/local-setup.md#run-with-docker-compose) for safe key generation and full setup.

```bash
docker compose config --quiet
docker compose up --build --wait --wait-timeout 180
docker compose ps
```

Open [the application](http://127.0.0.1:5173). The default Compose mode exposes only the frontend on loopback; a reverse proxy handles public HTTPS on the server. A new database does not contain login accounts. For a dedicated local demo, follow the [database guide](database/README.md).

For Swagger and PostgreSQL on host ports 8080 and 5433:

```bash
docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build --wait --wait-timeout 180
```

Use [Swagger UI](http://127.0.0.1:8080/swagger-ui.html). Do not expose the development ports publicly. Stop the stack with `docker compose down` (without `-v`) to retain database data.

Other launch modes:
- [Maven/Vite local development and isolated demo](docs/development/local-setup.md).
- [Dedicated defense environment](database/DEFENSE-DEMO.md).
- [EC2 deployment](docs/deployment/github-actions-ec2.md).
- [Troubleshooting](docs/development/local-setup.md#troubleshooting-and-checks).

## Documentation

Start at the **[documentation index](docs/README.md)**.

- [API quick start](docs/api/README.md) · [OpenAPI](docs/api/openapi.yaml) · [Error handling](docs/api/error-handling.md).
- [Database architecture](docs/database/database.md) · [Security](docs/security.md) · [RBAC](docs/rbac.md).
- [Caching](docs/architecture/caching-layer.md) · [Distributed tracing](docs/architecture/distributed-tracing.md) · [Monitoring setup](monitoring/README.md).
- [Testing and evidence](docs/testing/README.md) · [Research report](docs/experiment/experiment-results.md).

## Project status and limitations

The implemented application supports the core receive-to-putaway workflow, administration, classification, imports and comparison experiments. MEDIUM validation covered 30 inputs and three strategies; W1 reduced mean putaway distance and completed relocations against both baselines in all three scenarios. Utilization was unchanged. Short-life accessibility lagged both baselines in S1 and S2; B2 achieved a shorter frequency-weighted outbound path. The BA experiment outcome remains **Partially achieved**. LARGE has one completed comparison out of nine. See the [experiment report](docs/experiment/experiment-results.md) and [exploratory follow-up](docs/experiment/exploratory-follow-up.md).

The latest archived distributed-tracing validation (23 December 2026) recorded 382/382 backend tests and 91.94% line coverage using direct JUnit/JaCoCo execution. This is not a new Maven/CI result; see [verification evidence](docs/testing/evidence/distributed-tracing/README.md). CI enforces an 80% backend line-coverage gate. Human SI3 evaluation remains unmeasured in the supplied evidence.

## Security

Keep secrets in local environment files or deployment secret storage. Never commit `.env`, real credentials, private keys or confidential monitoring destinations. Use HTTPS outside local development and restrict access to management endpoints.

This is an educational bachelor's degree project.
