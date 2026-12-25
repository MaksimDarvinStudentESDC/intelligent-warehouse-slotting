# Distributed tracing

## Purpose and boundaries

The warehouse backend remains a single Spring Boot service. It now emits end-to-end HTTP traces, nested business-operation spans and trace context across the existing bounded CSV import executor. These are service-internal and cross-thread traces; independently deployed application microservices have not been introduced. Trace storage/querying is delegated to the monitoring service Grafana Tempo. No database migration or API contract change is required.

```mermaid
flowchart LR
  USER[HTTP client] --> API[Spring Boot backend]
  API --> REC[Recommendation / constraints / ranking]
  REC --> DB[(PostgreSQL)]
  REC --> CACHE[Caffeine configuration cache]
  API --> IMPORT[CSV submission]
  IMPORT --> WORKER[Existing bounded executor]
  WORKER --> DB
  API -->|OTLP HTTP| TEMPO[Tempo]
  WORKER -->|Same trace / child span| TEMPO
  API -->|Structured logs + traceId/spanId| LOKI[Loki via Alloy]
  API -->|Metrics| PROM[Prometheus]
  PROM --> ALERT[Alertmanager]
  TEMPO --> GRAFANA[Grafana Explore]
  LOKI --> GRAFANA
  PROM --> GRAFANA
```

## Technology and implementation

Spring Boot 3.5.7 manages the Micrometer Tracing 1.5.5 bridge to OpenTelemetry 1.49.0 and the OTLP exporter. Boot automatically instruments HTTP requests and consumes W3C `traceparent` context. A small annotation-based aspect adds explicitly named internal spans on Spring beans; it executes outside transaction/cache advice to include the intercepted operation. Self-invocation bypasses Spring proxy advice, so overloaded recommendation methods do not add redundant nested spans. The explicit repository advice traces physical candidate loading, not every SQL statement. Scope closure restores the previous context even on failure.

| Span name | Scope |
| --- | --- |
| `warehouse.recommendation` | Recommendation service |
| `warehouse.db.candidates` | Physical candidate repository read |
| `warehouse.constraints.filter` | Shared feasibility filter |
| `warehouse.constraints.check` | Single-location validation |
| `warehouse.rank.weighted_score` | Weighted Score ranking |
| `warehouse.rank.nearest_feasible` | Nearest feasible ranking |
| `warehouse.rank.pick_frequency` | Pick frequency ranking |
| `warehouse.config.load` | Weighted Score configuration provider (hit or miss) |
| `warehouse.db.strategy_config` | Actual default strategy configuration database access; absent on a cache hit |
| `warehouse.db.strategy_top_n` | Live omitted-Top-N configuration read |
| `warehouse.db.classification` / `warehouse.db.demand_history` | Classification and forecast input reads |
| `warehouse.placement.confirm` | Placement confirmation, including the transactional operation |
| `warehouse.import.submit` | Import HTTP submission |
| `warehouse.import.process` | Background processing; child of the submitting span, including after HTTP 202 |

The importer captures the current span before enqueuing, starts the child when the worker begins (queue time is not included), and restores thread scope when it finishes. Fatal job failures and queue rejection mark the relevant business span as an error without exporting exception messages. Expected per-row CSV validation errors remain application job results, not necessarily whole-job trace failures.

The trace service resource is `warehouse-slotting`. Existing structured Logstash JSON logs automatically carry `traceId` and `spanId` when tracing is active. The existing `request_id` remains unchanged and is independent of tracing identifiers. Grafana includes the provisioned Warehouse Tempo data source, the existing Warehouse Loki data source's derived TraceID field, and a Tempo-to-Loki query using the shared trace ID. The backend is not modified to return credentials or traces in API responses.

## Configuration

| Environment variable | Standalone backend | Docker Compose |
| --- | --- | --- |
| `WAREHOUSE_TRACING_ENABLED` | false by default | true by default |
| `WAREHOUSE_TRACING_SAMPLING_PROBABILITY` | 0.1 | 0.1 |
| `WAREHOUSE_TRACING_OTLP_ENDPOINT` | `http://127.0.0.1:4318/v1/traces` | `http://tempo:4318/v1/traces` |

For a controlled demo set sampling to `1.0` temporarily. Restore `0.1` for the modest server workload afterwards. The probability applies to root traces; incoming sampled W3C context may influence sampling. It is not a request rate limit. When no collector is available, set tracing to false (recreate backend after changing Compose environment). The SDK exports sampled spans asynchronously in bounded batches (2048 queue, 512 batch, 5-second schedule); collector failure does not intentionally make a warehouse request fail. Export may be lost when the collector is unavailable, the queue is full or the process stops. Traces are diagnostic evidence, not durable audit records.

Privacy practices: custom spans carry fixed names and failure class only, not request payloads, names, SKUs, filenames, auth headers, JWTs, CSV cells, raw SQL, exception messages or stack traces. Raw HTTP high-cardinality URL attributes are removed; method, templated route and status remain for HTTP telemetry. Baggage propagation is disabled. Existing application logs retain their previous structured fields; tracing adds correlation IDs. Trace IDs are not credentials, and upstream identifiers are not proof of identity. Access to Grafana and diagnostic retention must remain controlled. The regression test explicitly checks for benign private markers and authorization token absence in the captured OTLP payload.

## Tempo deployment and limitations

The monitoring stack adds Tempo 2.9.0, single binary, local storage with a dedicated named volume initialized for the non-root user 10001, automatic compaction retention of 24 hours, no public host ports, and a 512 MiB memory limit with 384 MiB Go memory target. OTLP HTTP (4318) is reachable on the shared application/monitoring network, and the query endpoint (3200) is reachable to Grafana internally. Single-node local storage has no replication or hard total disk quota; check free disk space and host RAM before deployment, and reduce sampling or disable the exporter if necessary. Keep Grafana bound to loopback/SSH tunnel. Do not expose Tempo or its unauthenticated OTLP intake on the internet. This does not add a broker, microservices or high-availability tracing.

## Manual verification (local Docker Compose)

Use the same Compose project, environment and database as the existing local deployment. Stop conflicting local Vite processes if necessary. Do not remove any named volumes or reset the database.

From the root, in PowerShell, use the existing development stack with temporary full sampling:

```powershell
$env:WAREHOUSE_TRACING_SAMPLING_PROBABILITY = '1.0'
$env:WAREHOUSE_TRACING_ENABLED = 'true'
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d --build --wait
$app = docker compose -f docker-compose.yml -f docker-compose.dev.yml config --format json | ConvertFrom-Json
$env:WAREHOUSE_APP_PROJECT = $app.name
$env:WAREHOUSE_APP_NETWORK = $app.networks.frontend.name
Set-Location monitoring
docker compose -p warehouse-monitoring-local config --quiet
docker compose -p warehouse-monitoring-local up -d
docker compose -p warehouse-monitoring-local ps
```

Use the existing monitoring project name if different; preserve its `.env` and Grafana password. On first setup see [monitoring instructions](../../monitoring/README.md). `tempo-init` should finish successfully (normally `Exited (0)`); Tempo itself should continue running. Grafana provisions data sources on startup; recreate/restart Grafana with the existing volume if already running and the new sources do not appear.

1. Open Swagger `http://127.0.0.1:8080/swagger-ui.html` in the development Compose deployment. Authenticate as OPERATOR through the existing login endpoint. Use an awaiting batch with a feasible location and perform two Weighted Score GET requests with explicit topN=5 within 60 seconds. If the cache was already warm, wait more than its TTL before the first request.
2. Open Grafana `http://127.0.0.1:3001` and navigate to **Explore → Warehouse Tempo**. Select the last 15 minutes. Search the service `warehouse-slotting` or run TraceQL:
   ```
   { resource.service.name = "warehouse-slotting" && span:name = "warehouse.recommendation" }
   ```
   Allow several seconds for OTLP batching and Tempo indexing. Open an HTTP trace; expand nested business spans. Expect the config provider in both traces and `warehouse.db.strategy_config` only on the cold request. No span is created for a database read avoided by a hit.
3. In **Explore → Warehouse Loki**, run:
   ```logql
   {service="warehouse-backend"} | json | event="recommendation.calculation"
   ```
   Expand a recent log line. Copy `traceId` (not `request_id`) into Tempo's Trace ID query; the same trace should open. The provisioned derived field should also offer a **View trace** link, and Tempo's logs link should filter by the trace ID.
4. Trigger a controlled invalid strategy request in Swagger and confirm HTTP 400. Its trace should contain an error-marked `warehouse.recommendation` span (the HTTP server span may represent the handled 4xx normally). No submitted error message should appear as a custom span attribute.
5. For CSV import, use a PLANNER account and an approved small synthetic CSV on a dedicated local test warehouse. Submit the file and wait for its job to finish. Find the trace for `warehouse.import.submit` and expand `warehouse.import.process`. The latter retains the same Trace ID even if the HTTP response completed first. The job still uses the original in-memory queue, not a message broker. The worker's structured log contains the same trace ID and its own span ID.
6. If desired, validate placement on a dedicated demo batch (confirming placement changes warehouse state). Locate the `warehouse.placement.confirm` span and validation spans in Tempo. Never perform a synthetic placement against live warehouse data solely for tracing.
7. Save screenshots of the recommendation trace, related logs, import trace, and error trace. Restore the original sampling setting, for example `Remove-Item Env:WAREHOUSE_TRACING_SAMPLING_PROBABILITY` if it was absent beforehand, and recreate only the backend with the same Compose project/override files. No database reset or Grafana data-volume removal is needed.

For EC2, deploy the updated backend and monitoring folder with the existing release procedure and monitoring project name. Preserve `.env`, the existing Grafana/Prometheus/Loki volumes and the SSH tunnel. Do not switch a public service to full sampling without a short controlled verification window. Check memory/disk before starting Tempo.

## Automated verification

Run Docker Desktop or the existing dedicated PostgreSQL test DB, then from `backend/`:

```powershell
mvn "-Dtest=DistributedTracingPostgresTest" test
mvn clean verify
```

The test uses an isolated PostgreSQL schema, a real Spring Boot server and a random-port local HTTP OTLP receiver. It decodes the actual OTLP protobuf, verifies propagated W3C IDs, parent-child relationships (including cache miss/hit and background import), error span status, MDC log correlation, service name and absence of sensitive test markers. A second test verifies no-op behavior when tracing is disabled. The test receiver is not Tempo; a separate smoke run transfers the captured synthetic OTLP batches into an actual Tempo 2.9.0 binary and queries each trace by ID. See [validation evidence](../testing/evidence/distributed-tracing/README.md).

## References

- Spring Boot 3.5 tracing: https://docs.spring.io/spring-boot/3.5/reference/actuator/tracing.html
- Grafana Tempo data source and trace-to-logs: https://grafana.com/docs/grafana/latest/datasources/tempo/configure-tempo-data-source/configure-trace-to-logs/
- Tempo 2.9.0 release: https://github.com/grafana/tempo/releases/tag/v2.9.0

## Subsequent author verification

The author reported completing placement tracing, async-import tracing and Tempo-to-Loki correlation checks in the development environment. The original automated and static evidence remains in the [tracing evidence report](../testing/evidence/distributed-tracing/README.md); no newly captured trace export or production trace verification is claimed here.
