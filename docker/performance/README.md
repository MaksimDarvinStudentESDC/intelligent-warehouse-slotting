# Recommendation performance — NFR1 and NFR9

Run from the repository root with local Docker Desktop (Linux containers, Compose 2.24.4+), Windows PowerShell 5.1 and Node.js 20+. No host npm package installation is required. Check that `docker/.env.nfr.example` and `docker/docker-compose.nfr.yml` exist. The runner isolates synthetic data, network, volume, project and generated credentials from the main application. Never point it at the production or defense database.

The benchmark measures one-client HTTP latency, expected feasibility and query counts; the diagnostic extension below adds execution plans and controlled order comparisons.

## Standard benchmark

```powershell
$env:POWERSHELL_TELEMETRY_OPTOUT = '1'
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -CheckOnly
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1
```

Set the telemetry variable in the parent environment before launching PowerShell 7. If Windows blocks the downloaded script, review it and unblock that specific file. `-Smoke` uses 50 and 1,000 locations with one warm-up and three measured requests per series; it is not acceptance evidence. Use `-Port 5177` or `-TimeoutSeconds 600` if needed.

## Extended low-occupancy benchmark

```powershell
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Extended
```

Separate run with 1,000, 5,000 and 10,000 active locations. The first size is the control. Three cases and three strategies produce 27 series, 405 warm-up and 2,700 measured requests. Do not combine with -Smoke. Expect 27 rows in summary.csv; at 5,000 locations, C1/C2 have 4,997 and C3 4,996 feasible locations; at 10,000, 9,997 and 9,996 respectively.

Compare P95 for each case and strategy when the warehouse grows by factors of five and two. NFR1's threshold applies only to 1,000 locations. Only L1 is occupied in the low-occupancy benchmark; it does not model high occupancy or multiple simultaneous employees.

## Isolation and fixed protocol

The separate project warehouse-nfr-perf-<id> uses a fresh volume, local port 5176 and random credentials. The defense database and its .env are not used; pg_stat_statements is enabled only on the synthetic PostgreSQL instance. On success or failure the runner attempts to remove its own containers, networks and ownership-checked volume. Image and build cache remain. Do not run global cleanup or heavy concurrent tasks. The measurement client sends HTTP requests only to 127.0.0.1.

- The isolated Compose project creates synthetic fixtures using the same source and Dockerfiles. The standard workload grows a dedicated warehouse to 50, 100, 200, 500 and 1,000 active locations. No actual placement is confirmed. No forecast or classification history is used in the fixture.
- Occupied L1 has compatibility group A. L2, L3 and L4 are excluded by volume, weight and dimensions respectively.
- C1 has no group, C2 group A, C3 incompatible group B. Eligible counts are N−3, N−3 and N−4. One operator, three strategies, Top 5. Standard benchmark: 45 series, each with 15 warm-up and 100 sequential measured requests (900 measurements at 1,000 locations).
- Timer starts with the HTTP request through the local proxy and stops at the last response byte; authentication and JSON parsing are outside the timer. Verify HTTP 200, batch, strategy, candidate count, five unique locations, ranks, explanations and a numeric Weighted Score. The first failure aborts; incomplete series do not count as successful.
- NFR1 uses nearest-rank ceil(p × n). Maximum of nine P95 values at 1,000 locations must be ≤1,000 ms. Mean, median, P99 and maximum are reported separately.
- NFR9: for adjacent sizes calculate (P95₂/P95₁)/(N₂/N₁), where N is the active-location count before filtering. Values above 1 or changes in mean SELECT count require review. This is diagnostic, not proof of complexity; JVM warm-up, GC and measurement noise may affect results. Repeat a questionable run while retaining both reports.
- SELECT counts are deltas from pg_stat_statements for warehouse_app across 100 timed requests (without warm-up). Stable counts do not exclude every N+1 pattern. indexes.csv records idx_scan changes by table across the entire size including warm-up. PostgreSQL statistics update asynchronously. Reading most locations may reasonably use sequential scan; inspect relevant indexes and plans rather than treating any scan as acceptance.

## Occupancy benchmark

```powershell
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Occupancy
```

Run separately from -Smoke and -Extended. At each size (1,000, 5,000, 10,000), test 50%, 80% and 95% of active locations occupied. Of the occupied locations, 80% exhaust volume and weight; the others are half full. Create one group-A batch per occupied location and check v_location_occupancy_drift.

If K of N locations are occupied, expected feasible counts are N−0.8K−3 for C1/C2 and N−K−3 for C3; three empty locations violate separate constraints. At 10,000 and 95%, expect 2,397 and 497 respectively. Check each of the five returned locations against eligible IDs.

81 series, each with 15 warm-ups and 100 measurements. Outputs include report.md, three CSVs with occupancy_pct and latency-50.svg, latency-80.svg and latency-95.svg. Compare numeric P95/P99 for identical sizes, cases and strategies; plot axes may differ. This is an additional single-client study without an automatic NFR1/NFR9 verdict.

## Standard evidence

Each run writes a sibling log and unique directory under docker/performance-reports/ containing report.md, summary.csv, requests.csv, indexes.csv and latency.svg. Preserve the full report and data for the diploma. Investigate FAIL/REVIEW even after successful cleanup. CheckOnly, Smoke and incomplete outputs are not acceptance evidence. See [curated evidence](../../docs/testing/evidence/performance/extended/README.md).

## NFR9 diagnostic benchmark

NFR9 requires evidence that database queries use indexes and recommendation time grows no faster than linearly with the number of candidates, measured at two or more protocol warehouse sizes. The existing benchmark measures end-to-end HTTP P95 and query counts; this extension also captures actual SQL plans, per-query execution statistics, and the influence of execution order. It does not change application code or the production schema.

### Diagnostic smoke check (Windows PowerShell 5.1)

Keep the existing fixture.sql, grow.sql, occupancy.sql, occupancy.mjs, overlay.yml and Compose files. Start Docker Desktop in Linux container mode. The script builds a fresh isolated local stack; it does not operate on EC2 or the existing warehouse database. Run one command at a time.

```powershell
node --test .\docker\performance\nfr9-diagnostics.test.mjs
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -CheckOnly
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Smoke -Nfr9Order Descending
```

If Windows blocks the downloaded script after you have reviewed it, unblock only that file with `Unblock-File .\docker\test-nfr-performance.ps1`. No global execution policy change is necessary. A successful smoke run exercises 1,000 then 50 locations, three cases and three strategies at each size: 18 series, 54 measured requests. It is not acceptance performance evidence. Check smoke results and plans before proceeding.

### Full diagnostic measurements after successful smoke

Record the current revision and any tracked/untracked local changes. Keep the code, hardware, Docker resource settings and workload unchanged between runs. Close unnecessary workloads and run serially, never in parallel. Use the same synthetic case definitions and topN=5. The commands below each create a fresh, separate test stack.

```powershell
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Occupancy -Nfr9Order Ascending
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Occupancy -Nfr9Order Descending
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Occupancy -Nfr9Order Mixed
```

Standard run: 50, 100, 200, 500, 1,000 active locations with one occupied location; 45 series and 4,500 measured requests. Occupancy runs: 1,000, 5,000, 10,000 active locations at 50%, 80%, 95% occupied addresses; 81 series and 8,100 measured requests per run. Each full series uses 15 warm-up requests and 100 measured requests. The mixed order for the occupancy run is predetermined: 5,000 -> 10,000 -> 1,000. No occupancy selection based on observed latencies. Optional low-occupancy extension: `-Nfr9 -Extended -Nfr9Order Ascending` (27 series, 2,700 measured requests).

The original runner is used without diagnostic instrumentation when -Nfr9 is omitted.

### Diagnostic evidence and interpretation

Each run writes a unique directory and sibling text report in docker/performance-reports. Send only the relevant newly generated report directory and its sibling text report (not .env, private keys, raw Docker logs, or the whole repository).

- nfr9-metadata.json: code revision, tracked status, test-script hashes, runtime environment and test order.
- requests.csv, summary.csv: validated responses, all measured times, P95/P99, SELECT counts per request.
- indexes.csv: group-level index scan deltas (includes warm-up and measurement).
- query-stats.jsonl: per-query delta of SELECT/WITH statistics, including execution time and buffer counts. Mean database statement execution time per request is not end-to-end P95.
- sql-plans/: actual application query execution plans, including actual rows and buffers, obtained through separate additional requests after each measured group. Logging is disabled during timed requests; parameter logging is suppressed.
- jvm-snapshots.jsonl: optional management metric snapshots. If unavailable, do not claim a JVM/GC cause.
- nfr9-scaling.csv: adjacent comparable sizes by occupancy, case and strategy. P95 growth is divided by both active-location growth and actual feasible-candidate growth. Ratios above 1 or changing SELECT counts trigger REVIEW, without rounding away failures.
- nfr9-report.md: diagnostic summary; report.md: original benchmark summary.

Analyze plans rather than requiring every query to show an index scan. A sequential scan over most locations may be appropriate, but the relevant selective lookups and compatibility joins require review. The SQL timings and JVM metrics help localize possible bottlenecks, not prove causation. Execution-order sensitivity should be reported, not used to select only favorable runs. Finite tests cannot establish an asymptotic complexity guarantee. Do not mark NFR9 Verified automatically.

The diagnostic mode shrinks only the isolated synthetic test warehouse. It uses VACUUM FULL/ANALYZE between sizes, outside measured samples, to reduce physical bloat effects. JVM warm-up, cache and physical layout effects may still occur; document them. The marker-based SQL plan capture uses PostgreSQL auto_explain on the dedicated disposable test instance.

The helper's automated tests validate ordering, query-counter deltas and failure detection, scaling calculations and extraction of marked plan entries. Full Docker/PowerShell/PostgreSQL execution still needs verification on the target local environment.
