# Backend caching layer

## Scope and design

The backend uses Spring Cache and Caffeine (in-process, Spring Boot managed dependency). The cache stores the validated, immutable `WeightedScoreConfig` returned by `WeightedScoreConfigProvider.loadDefault()`: distance, class, shelf-life and utilization weights and the shelf-life horizon. It is a single **global** active profile, not a per-user or per-warehouse value. The active W1 profile is frozen by V9. The cache reduces repeated configuration reads without caching the result of the ranking algorithm.

```mermaid
flowchart TD
    R[WeightedScoreStrategy] --> P[Cached configuration provider]
    P --> C{Caffeine entry fresh?}
    C -->|Hit| V[Immutable configuration]
    C -->|Miss or expiry| DB[(PostgreSQL strategy_configs)]
    DB --> W[Validate and cache]
    W --> V
    V --> RANK[Rank live feasible candidates]
    LIVE[Current warehouse and classification data] --> RANK
```

This is cache-aside loading through Spring's `@Cacheable(sync = true)` proxy. A cold load reads PostgreSQL; subsequent loads use the in-memory value until its write-based expiry. Concurrent misses for the same key share one load. Reads do not extend expiry. Missing or invalid configurations throw an exception and are not cached. Database failures on a miss are not hidden by a stale fallback.

| Setting | Default / policy |
| --- | --- |
| Cache name | `weightedScoreConfig` |
| Provider | Caffeine via Spring Cache |
| Key | Single no-argument key |
| Maximum entries | 1 |
| Expiration | 60 seconds after a successful write into the cache |
| Allowed TTL | 1–300 seconds when enabled |
| Statistics | Enabled; published through Micrometer/Prometheus |
| Restart | Clears the in-memory cache |

Deliberately **not cached**: location occupancy and capacity, batch status/expiry, compatibility and other hard constraints, latest ABC/XYZ classification, default `topN`, security data, and final recommendation responses. Every request still runs the live feasibility and ranking pipeline. Historical experiment profiles are not affected.

## Configuration and consistency

In the existing Docker Compose deployment, configure these optional variables in the root `.env` or shell:

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `WAREHOUSE_CACHE_STRATEGY_CONFIG_ENABLED` | `true` | Set `false` for direct database reads (NoOpCacheManager); useful for A/B tests. |
| `WAREHOUSE_CACHE_STRATEGY_CONFIG_TTL_SECONDS` | `60` | Write-based expiry, 1–300 seconds. |

Recreate the backend after changes to these environment variables. No database migration or cache container is required. The PostgreSQL database remains the source of truth. If maintenance switches the default row, an existing entry may serve the previous weights until expiry; the first load after expiry fetches the current row. Restart the backend after the committed switch if immediate refresh is required, or disable caching during the operation. Do not edit frozen profile weights directly. There is no public cache eviction endpoint and no distributed invalidation. In a future horizontally scaled deployment, each instance has its own cache and the same bounded expiry policy; a shared cache and explicit invalidation would need separate design.

## Observability

The existing management listener on port 9091 publishes Caffeine statistics via the Spring Boot cache metrics integration. It is not exposed as a new public port. Use the existing Prometheus scrape job and the Warehouse Slotting Backend Grafana dashboard.

- `cache_gets_total{job="warehouse-backend",cache="weightedScoreConfig",result="hit"}`
- `cache_gets_total{job="warehouse-backend",cache="weightedScoreConfig",result="miss"}`
- `cache_size{job="warehouse-backend",cache="weightedScoreConfig"}`

Counters are cumulative for the process; compare deltas, not absolute values across restarts. An idle cache may retain an expired entry in its estimated size until maintenance/access; hits/misses are the reliable evidence of expiry. With caching disabled, the Caffeine series are absent. A cache miss is expected on first access and after expiration; it is not an error by itself.

## Verification

Start Docker Desktop (or the Docker daemon) before invoking Maven so the existing Testcontainers helper can create isolated PostgreSQL databases. If using the existing WAREHOUSE_TEST_DB_URL override instead, point it only at a dedicated test database with the required warehouse_owner role. No manual database is required in Testcontainers mode. See the [root setup guide](../../README.md).

```powershell
cd backend
mvn "-Dtest=StrategyCachingConfigTest,StrategyCachingPostgresTest" test
mvn clean verify
```

For manual verification in a running local development Compose deployment:

1. Rebuild and recreate the backend using the same Compose project/override files and existing environment (see the root guide). Use the existing Swagger UI at `http://127.0.0.1:8080/swagger-ui.html` if the development override is active. Alternatively, use the application's existing recommendation flow.
2. Authenticate as an authorized user. Choose an awaiting batch with at least one feasible location. Issue the same request several times within the TTL: `GET /api/recommendations/batches/{batchId}?strategy=weighted_score&topN=5`. Do not confirm placement. A batch with no feasible candidates does not access the cached configuration.
3. Before/after requests, run from the project root (PowerShell):

   ```powershell
   docker compose exec -T backend curl -fsS http://127.0.0.1:9091/actuator/prometheus |
       Select-String 'cache_gets_total\{|cache_size\{'
   ```

   Use the same Compose project name and override files as the running stack. A cold request increases misses by one; requests within 60 seconds increase hits and should leave misses unchanged in an otherwise idle backend. With unchanged warehouse data the ranking remains the same.
4. Wait more than 60 seconds from the successful cold load, then make the same request. The miss count should increase and the next request should hit again.
5. Where the monitoring stack is running, open Grafana's Warehouse Slotting Backend dashboard. The cache request counters and entry count should appear after the Prometheus scrape interval. No additional public endpoint is needed.
6. Optional local control: set `WAREHOUSE_CACHE_STRATEGY_CONFIG_ENABLED=false`, recreate the backend, repeat the requests, and verify that the Caffeine metrics disappear. Restore the original environment and recreate the backend again. Do not change production settings just for this test.

The PostgreSQL integration test compares the same 20 configuration loads with caching disabled and enabled, verifies actual repository invocations, returned configuration equality, the cache metrics, continued live lookup of `topN`, and refresh after an isolated default-profile switch. See [test evidence](../testing/evidence/caching-layer/README.md). This comparison measures configuration database reads only, not overall API latency.
