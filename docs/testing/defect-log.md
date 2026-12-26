# Defect log

Review date: 18 December 2026. Reconstructed from the supplied project archive (22)(1), Git history, preserved historical measurements and test XML. HEAD of the archive: `5c4477e2cb64d4bb94852ffbeb931636d1b8cc18` (modified working tree; not the historical test SHA). The original issue tracker, detection timestamps and retest CI run URLs were not supplied. Fix commits are known; their parents are source-inspection references, not proof of when defects were first detected.

Severity is assigned retrospectively by impact: Major = material functional/performance failure with a workaround or limited scope; Minor = localized or documentation discrepancy; Critical = system unavailable, data corruption or serious security impact. No Critical defect was established. Fixed means a correcting change was located; Closed requires a passing retest tied to the final candidate. Historical PASS is not a claim of final-candidate verification.

## Register (5 confirmed discrepancies, including one documentation defect)

| ID | Title | Requirement | Severity | Status | Fix commit | Retest evidence |
|---|---|---|---|---|---|---|
| PERF-01 | C3 recommendation latency exceeds 1 second | NFR1 | Major | Fixed — historical retest passed | [40aa2bb](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/40aa2bbb9dcb0228433aa3b98ec1996e9fcd691a) | [evidence/C3-before.csv](evidence/C3-before.csv); [evidence/C3-after.csv](evidence/C3-after.csv); [recommendation-performance.md](recommendation-performance.md); [evidence/defects/backend-retest-extract.csv](evidence/defects/backend-retest-extract.csv) |
| DEF-002 | Nearest feasible uses the wrong distance metric | US4.5 | Major | Fixed — historical retest passed | [a53d4f1](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/a53d4f1d8e5ad25e7b192dc9b41ea39335a1b798) | [evidence/defects/backend-retest-extract.csv](evidence/defects/backend-retest-extract.csv); [../../backend/src/test/java/com/warehouse/slotting/service/NearestFeasibleStrategyTest.java](../../backend/src/test/java/com/warehouse/slotting/service/NearestFeasibleStrategyTest.java) |
| DEF-003 | Omitted Top N bypasses configured default | US4.1 | Minor | Fixed — historical retest passed | [40aa2bb](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/40aa2bbb9dcb0228433aa3b98ec1996e9fcd691a) | [evidence/defects/backend-retest-extract.csv](evidence/defects/backend-retest-extract.csv); [../api/validation-results.md](../api/validation-results.md); [../../backend/src/test/java/com/warehouse/slotting/service/RecommendationServiceTest.java](../../backend/src/test/java/com/warehouse/slotting/service/RecommendationServiceTest.java) |
| DEF-004 | Newly registered batch cannot be edited in the same receiving session | US1.4 / US5.1 | Major | Fixed — retest pending | [3130fbd](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/3130fbde945084340e90e49324bb8f3833d63aa0) | [../../frontend/src/tests/ReceiveBatchPage.test.tsx](../../frontend/src/tests/ReceiveBatchPage.test.tsx) |
| DEF-005 | OpenAPI server URL hard-coded to localhost:8080 | NFR10 (API documentation) | Minor | Fixed — retest pending | [6894934](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/68949345a6c32d1f1a1dcc817f363c3c936d6d38) | [../api/openapi.yaml](../api/openapi.yaml); [../../backend/src/main/resources/static/openapi.yaml](../../backend/src/main/resources/static/openapi.yaml) |

## PERF-01 — C3 recommendation latency exceeds 1 second

- **Detected version / provenance:** Stage 7; exact failing SHA unknown
- **Steps:** At 1,000 storage addresses with incompatible group C3, request Top 5 using each strategy; 100 timed serial requests per strategy.
- **Expected:** P95 <= 1,000 ms for each strategy.
- **Actual:** P95: nearest_feasible 2594.02 ms; pick_frequency 1368.83 ms; weighted_score 1394.23 ms.
- **Correction:** Bulk compatibility conflict lookup instead of per-location queries.
- **Fix commit:** [40aa2bbb9dcb0228433aa3b98ec1996e9fcd691a](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/40aa2bbb9dcb0228433aa3b98ec1996e9fcd691a)
- **Retest:** PASS historically: 112.03 / 125.42 / 131.60 ms P95; final SHA not established.
- **Evidence:** [evidence/C3-before.csv](evidence/C3-before.csv); [evidence/C3-after.csv](evidence/C3-after.csv); [recommendation-performance.md](recommendation-performance.md); [evidence/defects/backend-retest-extract.csv](evidence/defects/backend-retest-extract.csv)
- **Candidate retest procedure:** Repeat NFR1 on final candidate; verify compatibility exclusion.

## DEF-002 — Nearest feasible uses the wrong distance metric

- **Detected version / provenance:** Parent of a53d4f1 (source inspection; original detection date unknown)
- **Steps:** Compare two feasible locations with opposite ranking by receiving versus picking/shipping distance.
- **Expected:** Rank by distance from receiving, then location ID.
- **Actual:** Pre-fix strategy ranked by outbound picking/shipping distance.
- **Correction:** Rank and explain by receiving distance; deterministic ID tie-break.
- **Fix commit:** [a53d4f1d8e5ad25e7b192dc9b41ea39335a1b798](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/a53d4f1d8e5ad25e7b192dc9b41ea39335a1b798)
- **Retest:** PASS in preserved Surefire case ranksByReceivingDistanceAndIgnoresOutboundDistances; exact tested SHA unknown.
- **Evidence:** [evidence/defects/backend-retest-extract.csv](evidence/defects/backend-retest-extract.csv); [../../backend/src/test/java/com/warehouse/slotting/service/NearestFeasibleStrategyTest.java](../../backend/src/test/java/com/warehouse/slotting/service/NearestFeasibleStrategyTest.java)
- **Candidate retest procedure:** Run NearestFeasibleStrategyTest on final candidate; verify B1 ordering.

## DEF-003 — Omitted Top N bypasses configured default

- **Detected version / provenance:** Parent of 40aa2bb (source inspection; original detection date unknown)
- **Steps:** Configure Top N = 3; request recommendations without topN for a batch with >= 5 feasible locations.
- **Expected:** Use configured limit; explicit topN still overrides it.
- **Actual:** Previous controller passed hard-coded default 5.
- **Correction:** Controller accepts omitted topN; service reads and validates configuration.
- **Fix commit:** [40aa2bbb9dcb0228433aa3b98ec1996e9fcd691a](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/40aa2bbb9dcb0228433aa3b98ec1996e9fcd691a)
- **Retest:** PASS in preserved Surefire cases for omitted/explicit Top N; historical API batch 37 also reported 3, 7 explicit, 5 restored.
- **Evidence:** [evidence/defects/backend-retest-extract.csv](evidence/defects/backend-retest-extract.csv); [../api/validation-results.md](../api/validation-results.md); [../../backend/src/test/java/com/warehouse/slotting/service/RecommendationServiceTest.java](../../backend/src/test/java/com/warehouse/slotting/service/RecommendationServiceTest.java)
- **Candidate retest procedure:** Rerun M04 including omitted parameter with configured limit and boundary values.

## DEF-004 — Newly registered batch cannot be edited in the same receiving session

- **Detected version / provenance:** Parent of 3130fbd (source inspection; original detection date unknown)
- **Steps:** Register a batch, obtain recommendations, then attempt to edit its quantity without leaving the screen.
- **Expected:** Edit active batch in place, rerank and clear selection; do not create a second batch.
- **Actual:** Edit control and save path depended on resumedBatch, which was set only when reopening an existing batch.
- **Correction:** Track active batch for both fresh and resumed sessions; update and rerank same ID.
- **Fix commit:** [3130fbde945084340e90e49324bb8f3833d63aa0](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/3130fbde945084340e90e49324bb8f3833d63aa0)
- **Retest:** Regression test exists; no successful run artifact for this case in archive. Targeted execution here blocked before tests by missing Linux Rollup native dependency.
- **Evidence:** [../../frontend/src/tests/ReceiveBatchPage.test.tsx](../../frontend/src/tests/ReceiveBatchPage.test.tsx)
- **Candidate retest procedure:** Run test edits a newly registered batch and clears the old selection after re-ranking; confirm manual same-session edit.

## DEF-005 — OpenAPI server URL hard-coded to localhost:8080

- **Detected version / provenance:** Parent of 6894934 (source inspection; original detection date unknown)
- **Steps:** Inspect OpenAPI served from a different host/port; use the documented server for a request.
- **Expected:** Resolve against the current application server.
- **Actual:** Both specifications declared localhost:8080 even when app is served elsewhere. No actual failed HTTP request retained.
- **Correction:** Change server URL to relative /.
- **Fix commit:** [68949345a6c32d1f1a1dcc817f363c3c936d6d38](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/68949345a6c32d1f1a1dcc817f363c3c936d6d38)
- **Retest:** Both current YAML files have relative server URL (static verification); browser request retest not available. OpenApiContractTest does not check this URL.
- **Evidence:** [../api/openapi.yaml](../api/openapi.yaml); [../../backend/src/main/resources/static/openapi.yaml](../../backend/src/main/resources/static/openapi.yaml)
- **Candidate retest procedure:** Open Swagger at actual deployment URL and verify requests use its origin; check YAML parity.

## Separate QA and build findings (excluded from product defect totals)

| ID | Type | Finding | Correction / provenance | Status | Retest |
|---|---|---|---|---|---|
| QA-001 | Test infrastructure | Obsolete accessibility test assumptions | [05618e2](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/05618e2380fd3d5d034c19ace066893e5b15679e): Accessory test lacked product fixture and used obsolete validation text. Changed fixture and accessible assertions. No original failing CI run retained. | Retest pending | [../../frontend/e2e/accessibility.spec.ts](../../frontend/e2e/accessibility.spec.ts); Run accessibility.spec.ts on Chromium desktop/mobile and save results. |
| BUILD-001 | Build maintenance | Dependency lock-file synchronization | [2f47809](https://github.com/MaksimDarvinStudentESDC/intelligent-warehouse-slotting/commit/2f47809d42ae4ede6ad6bd9e0c760c714850b3a1): Commit adjusts transitive dependency lock entries. No original npm ci failure log retained; not counted as a proven application defect. | Verification pending | [../../frontend/package-lock.json](../../frontend/package-lock.json); Run npm ci from clean checkout and save output. |

## Summary and limitations

- Three of the five discrepancies have historical passing retest evidence (PERF-01, DEF-002, DEF-003); two require a first retained execution-level retest. All five have fixing commits. None is claimed closed on the final candidate.
- The QA/build findings are separated from application defects. A missing test or an unimplemented planned story is not automatically a defect. Rollback verification is a testing gap, not a confirmed rollback failure.
- See [backend-retest extract](evidence/defects/backend-retest-extract.csv) for selected testcase outcomes transcribed from the archive XML without copying environment properties. The SHA is explicitly unknown; this evidence cannot substitute for the final candidate CI artifacts.
- The CSV mirrors the five defect entries; QA/build findings are documented separately above.


## P1.9 restoration — 26 December 2026

This register was recovered from the 18 December QA package after the author confirmed that the five missing QA files were not in main at `e91ab3609be0204f15b05d41ec22d2d95a68e2b1`. The original defect evidence, fixing commits and historical statuses are retained; this restoration is not a new retest. Record the full tested revision and actual evidence after candidate verification. The accompanying CSV retains the same five historical entries. No existing traceability or API evidence documents are replaced by this package.


## P1.9.5 final-candidate retest addendum

For the subsequent 26 December verification, see the [final-candidate defect retest addendum](traceability/defect-retest-status.md) ([CSV](traceability/defect-retest-status.csv)). This supersedes the earlier *retest pending* statements to the extent explicitly verified there; the original register and historical CSV remain intact.

