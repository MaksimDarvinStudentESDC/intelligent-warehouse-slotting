# Containerization

## Architecture

```mermaid
flowchart LR
    Host["Browser or host reverse proxy"] -->|"127.0.0.1:5173"| UI["Nginx"]
    UI -->|"frontend network, HTTP 8080"| API["Spring Boot and Flyway"]
    API -->|"internal backend network, JDBC 5432"| DB["PostgreSQL 17"]
    DB --> Volume[("warehouse_postgres_data")]
```

The frontend joins only `frontend`. PostgreSQL joins only the internal `backend` network. Spring Boot joins both and uses Compose DNS to reach `postgres:5432`. The main configuration publishes only Nginx on host loopback. The explicit `docker-compose.dev.yml` overlay adds loopback ports 5433 and 8080 for local database tooling and Swagger. It adds a development-only bridge for PostgreSQL so host port forwarding works while the frontend stays off the database networks.

Compose starts Spring Boot after the PostgreSQL health check succeeds and starts Nginx after the Spring Boot health check succeeds.

## Images

| Service | Build and runtime | Runtime user |
| --- | --- | --- |
| Backend | Maven with Java 25 builds the executable JAR. The Temurin 25 runtime contains the JAR and HTTP probe tool. | UID/GID 10001 |
| Frontend | Node 22 builds React from the lockfile. Unprivileged Nginx serves the compiled assets. | Inherited from the Nginx image |
| PostgreSQL | The PostgreSQL 17 Alpine image adds the role-initialization script. | The official entrypoint prepares volume permissions and launches the database as `postgres`. |

Every external `FROM` is pinned to a Docker registry manifest digest. The standalone development and defense databases use the same PostgreSQL digest. The three locally built images use `${IMAGE_TAG}`. Set it to a release version or commit SHA and use a new tag for each published build. Update base digests deliberately and rebuild before measuring or publishing.

### Build stages and layer caching

```mermaid
flowchart LR
    Manifests["Dependency manifests"] --> Deps["Resolve dependencies"]
    Deps --> Build["Compile sources"]
    Build --> Baseline["baseline with build tools"]
    Build --> Runtime["runtime with JAR or dist"]
```

The backend copies `pom.xml` before downloading dependencies. The frontend copies `package.json` and `package-lock.json` before `npm ci`. Source changes rebuild the later layers while unchanged dependency manifests keep the dependency layers cacheable. The allowlisted build contexts exclude local environment files, build output and dependency directories.

## Containers

| Container | Role | Container port → host port | Volumes | Healthcheck | CPU / RAM limits |
| --- | --- | --- | --- | --- | --- |
| `postgres` | Stores data and initializes database roles on an empty data directory. | 5432 internal, 5433 on loopback with dev override | `warehouse_postgres_data` at `/var/lib/postgresql/data` | `pg_isready` over TCP, every 5 s. The TCP check waits for the final PostgreSQL server after initialization. | 1 CPU / 512 MiB |
| `backend` | Serves the REST API and executes Flyway migrations at startup. | 8080 internal, 8080 on loopback with dev override | None | HTTP GET `/openapi.yaml` every 5 s. This verifies Spring HTTP startup after database migration and schema validation. | 1 CPU / 768 MiB |
| `frontend` | Serves React assets and forwards `/api/*` to Spring Boot. | 8080 → 127.0.0.1:5173 | None | HTTP GET `/healthz` every 5 s. Use the README smoke check to verify the API proxy. | 0.5 CPU / 128 MiB |

Minimum allocated resources for the review setup are provisionally **2 vCPUs and 4 GiB RAM for Docker**, including first build overhead. Runtime limits total 2.5 CPUs and 1,408 MiB. The Docker host or Docker Desktop VM needs additional capacity for its own processes. The minimum is a starting allocation and requires validation on the review machine.

All services use `restart: unless-stopped` and Docker's `json-file` driver with rotation at 10 MiB and three files per container. Spring Boot uses graceful shutdown with 30 seconds per lifecycle phase and a 40-second container stop window. Nginx receives `SIGQUIT` with a 30-second stop window.

## Environment variables

| Variable in `.env` or Compose | Container | Meaning |
| --- | --- | --- |
| `IMAGE_TAG` | Compose | Required release version or commit SHA used to tag all three built images. |
| `POSTGRES_DB` | PostgreSQL, backend | Database name. Used as input to the backend JDBC URL. |
| `POSTGRES_ADMIN_USER`, `POSTGRES_ADMIN_PASSWORD` | PostgreSQL | Mapped to `POSTGRES_USER` and `POSTGRES_PASSWORD` for initialization. |
| `DB_APP_USERNAME`, `DB_APP_PASSWORD` | PostgreSQL, backend | Credentials for Spring's application data source. Keep username `warehouse_app` as required by the initialization script. |
| `DB_MIGRATOR_USERNAME`, `DB_MIGRATOR_PASSWORD` | PostgreSQL, backend | Flyway credentials. Keep username `warehouse_migrator`. |
| `DB_URL` | Backend | Compose supplies `jdbc:postgresql://postgres:5432/<POSTGRES_DB>`. The example's localhost URL is for running Spring Boot directly on the host. |
| `SPRING_PROFILES_ACTIVE` | Backend | Spring profile, defaults to `dev`. |
| `JWT_SECRET`, `JWT_EXPIRATION_SECONDS` | Backend | Base64-encoded random secret with at least 32 decoded bytes, and access-token lifetime in seconds. Lifetime defaults to 1800. |
| `JAVA_TOOL_OPTIONS` | Backend | Set by Compose to limit the Java heap to 50% of perceived container memory. |
| None required | Frontend | Nginx forwards relative `/api/` browser requests using Docker DNS. |

PostgreSQL initializes roles and passwords when the data volume is empty. Changing `.env` with an existing volume changes what clients send, while PostgreSQL keeps the previous role passwords. For planned rotation, connect with the current administrator credentials, change the relevant PostgreSQL role passwords, then update the deployment environment and recreate the affected containers. `docker compose down` retains the database volume.

For a fresh deployment, create the per-environment secret using the README instructions. The template leaves `JWT_SECRET` blank so the deployment fails early until a secret is configured. Keep demonstration fixtures and accounts on the dedicated demo database.

## Reproducing the metrics

Set up `.env` using the root README, then run the measurement script from PowerShell.

```powershell
docker version
docker compose version
powershell -NoProfile -File scripts/measure-containerization.ps1
```

The script pulls the pinned bases before timing. It builds the regular runtime images with `--no-cache`, then builds the `baseline` targets from the same source. The build-stage baseline retains the compiler, source and dependencies. Docker image inspection reports the sizes of those baseline images and the runtime images so the comparison uses the same source and platform. PostgreSQL compares the pinned upstream image with the thin project image that adds the init script.

Cold-start time measures container recreation until all health checks succeed. The script then reports a CPU and memory snapshot with `docker stats --no-stream`. Run on a dedicated measurement stack because it recreates its containers. Record the platform, Docker versions, image tag and whether the PostgreSQL volume was fresh or reused.

## Measured results

Historical baseline from before digest pinning, measured on 2 December 2026 using Docker Desktop on Windows, Linux containers (linux/amd64), and Docker Compose v2.40.3-desktop.1.

| Image | Baseline, bytes | Compose runtime, bytes | Size reduction |
| --- | ---: | ---: | ---: |
| Backend | 546,927,249 | 178,557,446 | 67.35% |
| Frontend | 145,409,756 | 26,014,666 | 82.11% |
| PostgreSQL | 117,384,508 | 117,375,786 | ~0.01% (observed difference) |

| Timing | Result | Scope |
| --- | ---: | --- |
| Build without layer cache | 396.98 s | All three Compose images, timed by the script. |
| Cold start to healthy | 66.94 s | All three containers recreated using built images and the existing PostgreSQL volume. |

`docker compose ps` reported all three services as healthy after the measured start. The PostgreSQL size difference is based on Docker image inspection. The database image embeds the initialization script. Run the measurement script again to report sizes and timings for the pinned images.

## CI/CD and monitoring follow-up

The [release workflow](github-actions-ec2.md) publishes the three application images by commit SHA; CI reuses the tested backend JAR via the ci-runtime target. The optional [monitoring stack](../../monitoring/README.md) adds metrics, logs, alerts and Tempo tracing. Keep observability endpoints private. Earlier image size/startup measurements remain dated observations, not results measured on the 24 December release.
