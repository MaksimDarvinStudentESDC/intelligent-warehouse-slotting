# NFR9 diagnostic benchmark

NFR9 requires evidence that database queries use indexes and recommendation time grows no faster than linearly with the number of candidates, measured at two or more protocol warehouse sizes. The existing benchmark measures end-to-end HTTP P95 and query counts; this extension also captures actual SQL plans, per-query execution statistics, and the influence of execution order. It does not change application code or the production schema.

## Windows PowerShell 5.1

Extract the archive into the repository root, merging the supplied docker directory. Keep the existing fixture.sql, grow.sql, occupancy.sql, occupancy.mjs, overlay.yml and Compose files. Launch Docker Desktop in Linux container mode. The script builds a fresh isolated local stack; it does not operate on EC2 or the existing warehouse database. Run one command at a time.

```powershell
cd C:\intelligent-warehouse-slotting
node --test .\docker\performance\nfr9-diagnostics.test.mjs
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -CheckOnly
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Smoke -Nfr9Order Descending
```

If Windows blocks the downloaded script after you have reviewed it, unblock only that file with `Unblock-File .\docker\test-nfr-performance.ps1`. No global execution policy change is necessary. A successful smoke run exercises 1,000 then 50 locations, three cases and three strategies at each size: 18 series, 54 measured requests. It is not acceptance performance evidence. Check smoke results and plans before proceeding.

## Full measurements after successful smoke

Record the current revision and any tracked/untracked local changes. Keep the code, hardware, Docker resource settings and workload unchanged between runs. Close unnecessary workloads and run serially, never in parallel. Use the same synthetic case definitions and topN=5. The commands below each create a fresh, separate test stack.

```powershell
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Occupancy -Nfr9Order Ascending
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Occupancy -Nfr9Order Descending
powershell.exe -NoProfile -File .\docker\test-nfr-performance.ps1 -Nfr9 -Occupancy -Nfr9Order Mixed
```

Standard run: 50, 100, 200, 500, 1,000 active locations with one occupied location; 45 series and 4,500 measured requests. Occupancy runs: 1,000, 5,000, 10,000 active locations at 50%, 80%, 95% occupied addresses; 81 series and 8,100 measured requests per run. Each full series uses 15 warm-up requests and 100 measured requests. The mixed order for the occupancy run is predetermined: 5,000 -> 10,000 -> 1,000. No occupancy selection based on observed latencies. Optional low-occupancy extension: `-Nfr9 -Extended -Nfr9Order Ascending` (27 series, 2,700 measured requests).

The original runner is used without diagnostic instrumentation when -Nfr9 is omitted.

## Evidence and interpretation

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
