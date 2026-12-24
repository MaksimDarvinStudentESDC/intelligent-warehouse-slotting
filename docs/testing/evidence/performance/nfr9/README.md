# NFR9 — Diagnostic HTTP scaling and indexed-query evidence

**Acceptance status: Partial.** NFR1 remains verified in the documented local benchmark scope.

**Evidence date:** 22 December 2026. **Historical working-tree base:** da02eb9d5a83ce7c14c3a62eaf4ac9be2d3042b3.

**Important:** these are recovered historical measurements, not new performance measurements of Release Candidate 3ed9ab23c0b454b9cfce4c50f3b0754f602eb875.

## Protocol

NFR9 requires indexed queries and recommendation time growing no faster than linearly with candidate count. The local protocol used serial Top-5 requests, 15 warm-up requests, and 100 measured requests per series, using combinations of three request cases and three recommendation strategies. Standard sizes were 50, 100, 200, 500, and 1,000; occupancy mode used 1,000, 5,000, and 10,000 locations with 50%, 80%, and 95% occupancy. SQL-plan requests were collected separately after timings; measured timings did not include auto_explain logging.

The archived metadata explicitly identifies local dirty builds and possible untracked files. PostgreSQL 17.12, Windows, Node 24.13.0 and local host details are recorded per run. Do not equate the historical working tree with the final SHA.

## Recovered raw runs

Original run directories with the selected baseline and two complete orderings are preserved in [raw-data.zip](raw-data.zip), under the archive-internal directory raw/. Extract the archive into a separate temporary directory for inspection; the extracted raw directory does not need to be committed to Git. Each contains its recorded requests, summary, SQL plans, metadata, query statistics and JVM snapshots; complete runs also contain growth comparisons. The baseline stopped early and has no final growth verdict.

| Run ID | Scope | Complete series | Recorded requests | Validated OK | Failed | Worst series P95 (ms) | Max individual (ms) | Consistent | Review |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 4a5b64d9568a | Baseline occupancy (incomplete) | 75 | 7,512 | 7,511 | 1 | 1561.10 | 9054.18 | — | — |
| fe7232e766e7 | Optimised standard ascending | 45 | 4,500 | 4,500 | 0 | 200.03 | 4043.20 | 29 | 7 |
| f437af93baa7 | Optimised occupancy ascending | 81 | 8,100 | 8,100 | 0 | 769.59 | 6954.88 | 46 | 8 |
| 370d78fd188d | Optimised standard descending | 45 | 4,500 | 4,500 | 0 | 125.07 | 305.73 | 24 | 12 |
| ed3dff8f9838 | Optimised occupancy descending | 81 | 8,100 | 8,100 | 0 | 242.86 | 343.27 | 39 | 15 |

The incomplete baseline recorded 75 complete series, 11 additional successful observations, and one timeout — no acceptance verdict. Each complete ordering has 45 standard and 81 occupancy series (12,600 validated requests), with 25,200 in the two orderings combined. The reported worst P95 at 1,000 locations in standard mode was 160.28 ms ascending and 125.07 ms descending, below the 1 s NFR1 criterion; maximum individual latency can be higher. The occupancy extension also remains below the 1 s series P95 limit in these complete runs.

## Comparison of identical occupancy series

Exactly 75 keys (locations, case, strategy, occupancy percentage) were present in completed series of the three occupancy runs. Recomputed arithmetic means of individual series percentiles; these are not pooled request percentiles.

| Matched series | Baseline (incomplete) | Optimised ascending | Optimised descending |
|---|---:|---:|---:|
| Series count | 75 | 75 | 75 |
| Mean series P95 (ms) | 283.73 | 142.63 | 56.42 |
| Mean series P99 (ms) | 745.80 | 235.98 | 73.54 |

[Matched series CSV](matched-occupancy.csv) · [Matched aggregate CSV](matched-summary.csv) · [Run summary CSV](run-summary.csv).

## Growth test

The supplied diagnostic labels compare adjacent sizes against growth in both the active-location count and the actual feasible-candidate count at equal case, strategy and occupancy; changed SELECT counts also prompt review. No tolerance or removal of outliers is applied.

| Ordering | Standard consistent / total | Occupancy consistent / total | Overall consistent / total | Review |
|---|---:|---:|---:|---:|
| Ascending | 29/36 | 46/54 | 75/90 | 15 |
| Descending | 24/36 | 39/54 | 63/90 | 27 |

Six comparison keys required review in both orderings. [All 180 original growth rows](growth-comparisons.csv) are consolidated without altering their labels. The results are descriptive and do not establish the required linear-growth property.

## SQL and query counts

The actual plan N10000-occupancy-95.txt (within [raw-data.zip](raw-data.zip) at archive-relative path raw/warehouse-nfr-perf-f437af93baa7/sql-plans/N10000-occupancy-95.txt) records 2,397 rows returned by the location prefilter and 7,603 rows removed (76.03%). It includes a sequential location scan; selective index use elsewhere in the recorded plans does not prove that every query uses an index. SELECT counts in the ascending occupancy series were 4–7 per measured request. Companion run files retain index definitions and query statistics. The diagnostic work concerns heap Top-N and SQL prefiltering; it is not evidence that later caching/tracing changes improved HTTP latency.

## Conclusion

The historical benchmark provides evidence of better observed HTTP latency and candidate filtering; however, strict growth checks still require review. Order, cache/JVM state, host load, incomplete baseline and local changes limit attribution. NFR9 remains Partial. This benchmark does not establish the LARGE simulation outcome or a bound on real warehouse picking routes. A separate final-release benchmark would be needed to claim release-specific performance.

## Integrity

[raw-sha256.txt](raw-sha256.txt) fingerprints all 88 preserved raw files, with paths relative to the extracted archive root. Extract [raw-data.zip](raw-data.zip) into a temporary directory, copy raw-sha256.txt next to the extracted raw/ directory, and verify each SHA-256 (for example, run sha256sum -c raw-sha256.txt from that directory). The digests and raw files are unchanged from the uncompressed evidence package. The derived CSVs are calculated directly from the raw summaries and growth CSVs; original evidence is not overwritten. The verification dates and revision scope must remain visible in any updated thesis.
