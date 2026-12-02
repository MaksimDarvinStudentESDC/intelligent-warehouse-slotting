# Containerization

## Architecture

```mermaid
flowchart LR
    Browser["Browser on localhost"] -->|"5173 / HTTP"| Frontend["React frontend served by Nginx"]
    Frontend -->|"/api/* / HTTP 8080"| Backend["Spring Boot API and Flyway"]
    Backend -->|"JDBC / TCP 5432"| DB["PostgreSQL 17"]
    DB --> Volume[("warehouse_postgres_data")]
```

Compose creates a project network with DNS names `frontend`, `backend`, and `postgres`. The API is also available on host port 8080 for Swagger, and the database on host port 5433 for local tools. Host bindings are restricted to loopback. Compose waits for PostgreSQL and then for the HTTP backend before starting dependent services.

## Images

| Service | Tags and purpose | Optimization | Size |
| --- | --- | --- | --- |
| Backend | `maven:3.9-eclipse-temurin-25` builds the Java 25 executable JAR. `eclipse-temurin:25-jre` provides the compatible runtime. | Dependency resolution precedes source copy for layer reuse. The runtime keeps the JAR, Java runtime and HTTP probe tool. It runs with UID/GID 10001. | 178,557,446 bytes |
| Frontend | `node:22-alpine` matches the CI Node major version and builds React using the lockfile. `nginxinc/nginx-unprivileged:alpine` serves the SPA and proxies API requests. | Package manifests are copied first for layer reuse. The Nginx runtime contains the compiled assets and configuration. It runs unprivileged on port 8080. | 26,014,666 bytes |
| PostgreSQL | `postgres:17-alpine` preserves the database major version used by the project and provides the official entrypoint and readiness probe. | The image adds one role initialization script. The named volume stores the database independently. | 117,375,786 bytes |

The build contexts use allowlists to exclude local environment files, build output and dependency directories.

## Containers

| Container | Role | Container port → host port | Volumes | Healthcheck | CPU / RAM limits |
| --- | --- | --- | --- | --- | --- |
| `postgres` | Stores data and initializes database roles on an empty data directory. | 5432 → 127.0.0.1:5433 | `warehouse_postgres_data` at `/var/lib/postgresql/data` | `pg_isready` over TCP, every 5 s. The TCP check waits for the final PostgreSQL server after initialization. | 1 CPU / 512 MiB |
| `backend` | Serves the REST API and executes Flyway migrations at startup. | 8080 → 127.0.0.1:8080 | None | HTTP GET `/openapi.yaml` every 5 s. This verifies Spring HTTP startup after database migration and schema validation. | 1 CPU / 768 MiB |
| `frontend` | Serves React assets and forwards `/api/*` to Spring Boot. | 8080 → 127.0.0.1:5173 | None | HTTP GET `/healthz` every 5 s. Use the README smoke check to verify the API proxy. | 0.5 CPU / 128 MiB |

Minimum allocated resources for the review setup are provisionally **2 vCPUs and 4 GiB RAM for Docker**, including first build overhead. Runtime limits total 2.5 CPUs and 1,408 MiB. The Docker host or Docker Desktop VM needs additional capacity for its own processes. The minimum is a starting allocation and requires validation on the review machine.

## Environment variables

| Variable in `.env` or Compose | Container | Meaning |
| --- | --- | --- |
| `POSTGRES_DB` | PostgreSQL, backend | Database name. Used as input to the backend JDBC URL. |
| `POSTGRES_ADMIN_USER`, `POSTGRES_ADMIN_PASSWORD` | PostgreSQL | Mapped to `POSTGRES_USER` and `POSTGRES_PASSWORD` for initialization. |
| `DB_APP_USERNAME`, `DB_APP_PASSWORD` | PostgreSQL, backend | Credentials for Spring's application data source. Keep username `warehouse_app` as required by the initialization script. |
| `DB_MIGRATOR_USERNAME`, `DB_MIGRATOR_PASSWORD` | PostgreSQL, backend | Flyway credentials. Keep username `warehouse_migrator`. |
| `DB_URL` | Backend | Compose supplies `jdbc:postgresql://postgres:5432/<POSTGRES_DB>`. The example's localhost URL is for running Spring Boot directly on the host. |
| `SPRING_PROFILES_ACTIVE` | Backend | Spring profile, defaults to `dev`. |
| `JWT_SECRET`, `JWT_EXPIRATION_SECONDS` | Backend | Base64-encoded random secret with at least 32 decoded bytes, and access-token lifetime in seconds. Lifetime defaults to 1800. |
| `JAVA_TOOL_OPTIONS` | Backend | Set by Compose to limit the Java heap to 50% of perceived container memory. |
| None required | Frontend | Nginx forwards relative `/api/` browser requests using Docker DNS. |

PostgreSQL only initializes credentials when the volume is empty. When reusing an existing volume, use its configured credentials in `.env`. `docker compose down` retains the named volume.

## Reproducing the metrics

Set up `.env` using the root README. From the repository root in PowerShell, pull the base images before timing and build the comparison targets after the timed production build. Use the same Docker engine and platform for all image sizes. Record the platform and Engine/Compose versions with the results.

```powershell
docker pull maven:3.9-eclipse-temurin-25
docker pull eclipse-temurin:25-jre
docker pull node:22-alpine
docker pull nginxinc/nginx-unprivileged:alpine
docker pull postgres:17-alpine
docker version
docker compose version
powershell -NoProfile -File scripts/measure-containerization.ps1
```

The script measures a no-layer-cache Compose build with local base images and reports Docker image sizes in bytes. The baseline uses the same source and build stages, with the Maven or Node build environment retained as the final image. The database comparison reports the inspected size of the upstream image and the locally built image containing the initialization script. The cold-start measurement recreates the containers with existing images and waits for all healthchecks. Existing containers are interrupted during the measurement, and named database data is retained. Record whether the tested volume was fresh or reused.

## Measured results

Measured on 2 December 2026 using Docker Desktop on Windows, Linux containers (linux/amd64), and Docker Compose v2.40.3-desktop.1.

| Image | Baseline, bytes | Compose runtime, bytes | Size reduction |
| --- | ---: | ---: | ---: |
| Backend | 546,927,249 | 178,557,446 | 67.35% |
| Frontend | 145,409,756 | 26,014,666 | 82.11% |
| PostgreSQL | 117,384,508 | 117,375,786 | ~0.01% (observed difference) |

| Timing | Result | Scope |
| --- | ---: | --- |
| Build without layer cache | 396.98 s | All three Compose images, timed by the script. |
| Cold start to healthy | 66.94 s | All three containers recreated using built images and the existing PostgreSQL volume. |

`docker compose ps` reported all three services as healthy after the measured start. The PostgreSQL size difference is based on Docker image inspection. The database image embeds the initialization script and no database size optimization was applied.
