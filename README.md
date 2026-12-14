# intelligent-warehouse-slotting

# Intelligent Warehouse Slotting

## Project Overview

An educational diploma project focused on developing a web-based system for intelligent warehouse storage location optimization.

The system aims to recommend suitable storage locations for incoming products or batches based on several criteria:

- Product movement frequency and demand dynamics.
- ABC/XYZ product classification.
- Product dimensions and weight.
- Available storage capacity.
- Distance to picking and shipping areas.
- Product compatibility constraints.
- Remaining shelf life and expiry dates.

The system uses a combination of hard constraints and multi-criteria ranking to evaluate suitable storage locations and generate explainable placement recommendations.

## Experimental results

- [Experiment report](docs/README.md)
- [Exploratory follow-up: relocation limits, scale and criteria](docs/experiment/exploratory-follow-up.md)
- [SI3 operator session materials](docs/testing/evidence/SI3-session.md)

## Technology Stack

| Component           | Technology        |
|---------------------|-------------------|
| Backend             | Java, Spring Boot |
| Frontend            | React             |
| Database            | PostgreSQL        |
| Database migrations | Flyway            |
| Version control     | Git, GitHub       |

## Main Features

Implemented functionality:

- JWT authentication and role-based authorization.
- Product creation, batch registration and warehouse location listing.
- ABC/XYZ classification and hard-constraint validation.
- Three recommendation strategies: nearest feasible, pick frequency and weighted score.
- Database-backed scoring weights, shelf-life-aware ranking and score breakdowns.
- Frontend strategy selection (weighted default), ranked cards, capacity snapshots and projected remaining capacity.
- Transactional placement confirmation and movement history.

Remaining work includes complete warehouse/catalog management, reproducible simulation, KPI comparison and full experimental validation.

## Project Structure

- `backend/` — Spring Boot application.
- `frontend/` — React application.
- `database/` — SQL migrations, seed data, views and database scripts.
- `docs/` — technical documentation and architecture diagrams.

## Project Status

The backend recommendation engine and placement workflow are implemented. The receiving frontend integrates all three strategies, explanations, capacity and confirmation. Local sequential performance testing passed at 1,000 locations after bulk compatibility optimization. Full experimental validation, concurrent PostgreSQL tests and remaining catalog/analytics workflows are pending.

## Choose a launch mode

| Mode | Frontend (host) | Backend (host) | PostgreSQL (host) |
| --- | --- | --- | --- |
| Full Docker Compose | 5173 | Internal | Internal |
| Full Docker Compose with dev override | 5173 | 8080 | 5433 |
| Isolated local demo (Maven/Vite) | 5173 | 8081 | 5434 |
| Normal local development | 5173 | 8080 | 5433 |

Use one frontend at a time. Stop the Compose frontend before starting Vite. For normal local development, also stop the Compose backend before starting Maven on port 8080. The isolated demo backend uses port 8081 and a separate database volume.

## Run with Docker Compose

Install Docker Engine with Docker Compose v2.24 or newer, or Docker Desktop using Linux containers. For a fresh deployment, copy `.env.example` to `.env` from the repository root and replace the three example database passwords with local values. Set `IMAGE_TAG` to the release version or commit SHA. On an existing installation, add `IMAGE_TAG` to the current `.env` and keep its active database credentials. Keep the application and migration usernames from the example. Set `JWT_SECRET` to a random Base64-encoded value with at least 32 decoded bytes.

Windows PowerShell:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
if (Select-String -Path .env -Pattern '^JWT_SECRET=\s*$' -Quiet) {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $secret = [Convert]::ToBase64String($bytes)
    (Get-Content .env) -replace '^JWT_SECRET=.*$', "JWT_SECRET=$secret" |
      Set-Content -Encoding ascii .env
}
```

On Linux or macOS, copy the template only if `.env` does not already exist. Generate a new secret with `openssl rand -base64 32` when initializing a new deployment. Keep the existing secret if active sessions must remain valid. Stop any local frontend on port 5173 before starting Compose.

```bash
docker compose config --quiet
docker compose up --build --wait --wait-timeout 180
docker compose ps
```

Open [the web interface](http://127.0.0.1:5173). In this mode, the host exposes only the frontend on loopback. On a server, route public HTTPS traffic through a host reverse proxy to this listener. To verify that Nginx reaches the API, run `curl -i http://127.0.0.1:5173/api/auth/me` (`curl.exe` in Windows PowerShell). An unauthenticated request should receive HTTP 401. Run `docker compose down` to stop the stack and retain the database volume.

For host access to Swagger on port 8080 and PostgreSQL on port 5433, opt into the development override.

```bash
docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build --wait --wait-timeout 180
```

With this override, open [Swagger UI](http://127.0.0.1:8080/swagger-ui.html). To seed a dedicated local development Compose database, use `powershell -NoProfile -File database/scripts/load-demo-data.ps1 -Environment Development` after the stack is healthy. See the [database guide](database/README.md).

### Containerization evidence

| Criterion requirement | Where implemented | How to verify |
| --- | --- | --- |
| Dockerfile and .dockerignore for each service | [Backend](backend/Dockerfile), [Frontend](frontend/Dockerfile), [Database](database/Dockerfile) | Run `docker compose build`. |
| Compose and environment template | [docker-compose.yml](docker-compose.yml), [.env.example](.env.example) | Configure `.env` and run `docker compose config --quiet`. |
| Image purpose, base, size and optimizations | [Image descriptions](docs/deployment/containerization.md#images) | Inspect Dockerfiles and run the measurements below. |
| Container roles, ports, volumes, environment, healthchecks and limits | [Container descriptions](docs/deployment/containerization.md#containers), [docker-compose.yml](docker-compose.yml) | Run `docker compose up --build --wait` and `docker compose ps`. |
| Environment variables, architecture, minimum RAM/CPU | [Containerization guide](docs/deployment/containerization.md) | Compare the network, settings and resource limits to the Compose configuration. |
| Build time, image size before/after, cold start | [Measurement procedure](docs/deployment/containerization.md#reproducing-the-metrics) | Run `powershell -NoProfile -File scripts/measure-containerization.ps1`. |

## Local development with Maven and Vite (Windows PowerShell)

Prerequisites: JDK 25, Maven, Node.js 24 (tested with 24.13.0), npm, Docker with Compose v2, and PowerShell 5.1 or later. Run commands from the repository root unless stated otherwise.

### 1. Configure the environment

On a fresh clone only, copy `.env.example` to `.env`. Replace placeholder database passwords with local values. Keep the configured application and migrator role names unchanged. Generate a Base64 JWT secret (at least 32 decoded bytes):

```powershell
Copy-Item .env.example .env
$bytes = New-Object byte[] 64
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
[Convert]::ToBase64String($bytes)
```

Paste the generated value into `JWT_SECRET` in `.env`. Do not commit this file. For these instructions use plain, unquoted KEY=VALUE entries, without inline comments.

### 2. Start the isolated demo database

If the full Compose stack is already running, release the frontend port from the repository root:

```powershell
docker compose stop frontend
```

This does not delete database data or stop PostgreSQL.

```powershell
docker compose -p warehouse-init-test -f docker-compose.init-test.yml up -d
docker compose -p warehouse-init-test -f docker-compose.init-test.yml ps
```

Wait for healthy status. The initialization script creates database roles on an empty volume only. Flyway applies V1–V6 when the backend starts. Existing volumes are not reinitialized.

### 3. Start the backend (terminal A, repository root)

Docker Compose reads `.env`, but a host Maven process does not automatically import it. Load the local settings into this PowerShell session:

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
$env:DB_URL = 'jdbc:postgresql://localhost:5434/warehouse_slotting'
$env:SERVER_PORT = '8081'
Set-Location backend
mvn spring-boot:run
```

Wait for Flyway V6 or V7 and Tomcat on 8081. Keep this terminal running. Use the default database name in `.env.example` for these commands.

### 4. Load demo data (terminal B, repository root)

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File database/scripts/load-demo-data.ps1
```

The loader targets the isolated database by default and runs ABC/XYZ classification via the backend. See [database instructions](database/README.md) for expected data and rerun behavior.

### 5. Start frontend (terminal C, repository root)

```powershell
Set-Location frontend
npm ci
$env:VITE_API_PROXY_TARGET = 'http://localhost:8081'
npm run dev -- --port 5173 --strictPort
```

Open http://localhost:5173. The following accounts are for local testing.

| Login | Role | Availability |
| --- | --- | --- |
| `demo_operator` | Operator | Created by the demo data loader. Use it to receive batches. |
| `demo_manager` | Manager | Created by the demo data loader. Use it to view locations and movement history. |
| `demo_planner` | Planner | Created by the demo data loader. Use it to run classification and view locations. |

Demo accounts are available only in the database seeded by the loader. Existing development accounts are not required for a fresh installation.

Import and strategy comparison pages remain placeholders. On a fresh seed, warehouse ID 1 has 42 locations; the free-space filter shows 41. Duplicate batch code `DEMO-SHELF-LONG` and an unknown product ID demonstrate readable error messages (`Batch code already exists` and `Product not found`). Use a unique batch code for successful receiving.

### Normal development environment

Stop the Compose frontend and backend first (`docker compose stop frontend backend`). Use `docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d postgres` for the main database (5433), load `.env` into the backend terminal as above without the test DB override, and use backend port 8080 (`$env:SERVER_PORT = '8080'`). Vite defaults to 8080; remove a previous override with `Remove-Item Env:VITE_API_PROXY_TARGET -ErrorAction SilentlyContinue`. Seed only a dedicated local demo database with `-Environment Development` (confirmation required). Never reset an existing database merely to load fixtures.

### Troubleshooting and checks

If port 5173 is occupied, run `docker ps` and stop the Compose frontend with `docker compose stop frontend` from the repository root, or stop the other Vite process. Vite uses strict port binding and will fail rather than silently choose another port. Open the URL printed by Vite.

If a legacy account works but a demo account does not, verify the frontend proxy target and backend database URL against the launch-mode table above. The isolated demo uses backend 8081 and PostgreSQL 5434. Do not reset passwords or remove volumes merely to resolve an environment mismatch.

After pulling changes, stop local processes using ports 5173 and 8080 before rebuilding the full Compose deployment with `docker compose up --build --wait --wait-timeout 180`. Rebuilding preserves the database volume; it does not automatically seed demo accounts.

For Vite `ECONNREFUSED` / HTTP 500, check `Test-NetConnection localhost -Port 8081` (or 8080 for development). Start the matching backend, set the proxy target in the same terminal as Vite and restart Vite. `mvn clean verify` builds/tests but does not keep a server running.

From `frontend/`: `npm run lint`, `npm run format:check`, `npm run build`, `npm run test`. To apply formatting use `npm run format`. From `backend/`: `mvn clean verify`.

Recorded regression: 232 backend tests and JaCoCo gates passed on 2026-12-01. The latest local frontend regression passed 40 Vitest tests, the production build and Prettier format check. ESLint reported zero errors and one accepted warning; dependency build warnings remain. The updated unknown-product message was manually verified on desktop and mobile against the isolated demo backend. The restored demo loader was successfully rerun on the existing seeded test database. All four CI jobs passed for commit `2f47809`; CI for the subsequent frontend and documentation changes is pending.

## Getting Started and Documentation

- [Setup and API guide](docs/api/README.md)
- [OpenAPI contract](docs/api/openapi.yaml)
- [Recommendation engine](docs/architecture/recommendation-engine.md)
- [E4/E5 requirements traceability](docs/requirements/recommendation-traceability.md)
- [Backend architecture](docs/architecture/backend-architecture.md)
- [Database](docs/database/database.md)
- [Performance results and limitations](docs/testing/recommendation-performance.md)
- [Validation evidence](docs/api/validation-results.md)

Run `mvn clean verify` from `backend/` to execute the backend checks and JaCoCo gate.

## Security

Application credentials and sensitive configuration must be provided through environment variables.

No passwords, API keys or other secrets should be committed to this repository.

## Disclaimer

This is an educational project developed as part of a bachelor's degree diploma.