# NFR3 · Coverage of input validation on write routes

> Release follow-up (24 December 2026): see the [NFR3 evidence](evidence/nfr3/README.md) and [final regression](evidence/final-release/README.md). The final suite passed 382 backend and 82 frontend tests, including the scoped input/security cases. Earlier planned or pending steps below describe the historical preparation state, not the final release status. No new test execution is claimed here.

Scope follows the 17 POST/PUT operations in the current OpenAPI contract (the import path includes seven data types). The table distinguishes executed evidence from additional regression tests that still require execution.

| Write routes | Operations | Validation and evidence |
|---|---:|---|
| Structure zones POST and PUT | 2 | Existing POST overlength rejection and literal name round-trip. SQL-like code/name POST/PUT round-trip added in SqlInjectionPostgresTest (successful rerun reported by author on 22 December 2026); Stage 6 adds POST/PUT exact-size and invalid-boundary regressions (execution pending). |
| Structure locations POST and PUT | 2 | Existing POST overlength rejection without a record; POST and PUT literal code round-trip. Additional SQL-like code POST/PUT round-trip added (successful rerun reported by author on 22 December 2026); Stage 6 adds POST/PUT text, numeric precision, dimensions, distance, occupancy and version boundaries (execution pending). |
| Placement confirm POST | 1 | Existing tests cover the reason for an alternative location and rejection of missing or blank reasons. SQL-like reason persistence added (successful rerun reported by author on 22 December 2026); Stage 6 adds 500/501-character reason, ID/version and forecast boundaries with persisted-state checks (execution pending). |
| Product catalog POST and PUT | 2 | Both DTOs require nonblank SKU/name (64/255 maximum), positive IDs when supplied, positive dimensions and weight, weight precision of 7 integer and 3 fractional digits, and positive optional shelf life. Creation also requires a positive warehouse ID. Both service paths reject a derived unit volume >= 100000000 dm³. CatalogServiceTest and CatalogInputPostgresTest passed on 22 December 2026: numeric/text boundaries, 400 responses, valid maximum-length values and absence of persisted changes on rejected writes. |
| Batch POST and PUT | 2 | Both DTOs validate positive product ID and quantity, nonblank code (64 maximum) and required receiving date. The service validates expiry and checks rounded volume/weight are positive and < 1000000000. CatalogServiceTest and CatalogInputPostgresTest passed on 22 December 2026: invalid inputs, derived totals and valid maximum-length codes. |
| Admin user POST | 1 | Existing account validation; SQL-like login and display-name round-trip/authentication added (successful rerun reported by author on 22 December 2026); Stage 6 adds required account field, 64/128-character, 8/72-character and UTF-8 byte-limit regressions (execution pending). |
| Experiments POST | 1 | Service checks required fields, scale/purpose, name length (128) and implementationVersion length (64). SQL-like name/version persistence added (successful rerun reported by author on 22 December 2026); Stage 6 adds required/enum/date fields and exact name/version-length validation (execution pending). |
| CSV imports POST | 1 | Existing parser/metadata tests cover CSV structure and business validation. Stage 5 adds local HTTP/PostgreSQL regressions for all seven data types, upload metadata/size/encoding/format, row isolation, authorization and job ownership; successful retest reported by author. The verified XSS suite covers rendering of mocked import metadata and errors, not server-side CSV processing. |
| Login POST | 1 | Authentication input is handled separately from user-authored text persistence. SQL-like credential alternatives and correct-login control added (successful rerun reported by author on 22 December 2026). Stage 6 adds blank/oversize and 72-byte authentication boundaries (execution pending). |
| Archive/deactivate/role change/classification POST or PUT | 4 | Stage 6 adds HTTP checks for missing targets, invalid role, administrator self-protection and classification date/share/horizon boundaries (execution pending); existing authorization tests also apply. |
| **Total** | **17** | Full NFR3 acceptance remains pending. |

The DB precision limits are taken from the existing PostgreSQL schema. The batch volume check also rejects a positive pre-rounding volume if it would round to 0.000 dm³; the DB requires positive stored totals. No migration or endpoint is introduced.

The frontend lint rule rejects JSX use of dangerouslySetInnerHTML. The existing React regression test covers literal rendering in a recommendation card. The additional XSS regression suite below covers further UI rendering paths. These are targeted checks and not proof of complete XSS protection.

## Secret scan (22 December 2026)

At commit 11c1dabc52c2870abf82eeb48b55336871bf9e0d, the author ran Gitleaks 8.30.1 on 67 Git commits and on the tracked HEAD snapshot. Each scan returned two findings (exit code 1). The two findings were reviewed as false positives: an empty JWT secret assignment followed by the numeric JWT expiration setting in the environment example and API README; the corresponding historical lines were confirmed empty/numeric by the author. No actual credential was identified among the findings. The local .env file is ignored and not tracked. Untracked files and any newly changed or committed files are outside this scan's scope; rerun the scan on the final submission revision. No rule or file-wide exclusions were added.

## Executed catalogue validation regressions (22 December 2026)

The author ran the targeted suite (22 tests: 21 service cases and one real PostgreSQL HTTP integration test) and Maven clean verify (335 tests). Both builds succeeded, with zero failures, errors or skips; the configured JaCoCo coverage check passed. The exact numerical coverage and a new commit SHA were not supplied in the console output. This establishes the tested catalogue/batch validation scope, not full NFR3 acceptance.

## SQL injection regression tests (successful retest reported)

SqlInjectionPostgresTest starts the real Spring Boot application against an isolated, migrated WarehouseTestDatabase schema. It uses dynamically generated test credentials and a local loopback HTTP client. The SQL-like strings in the fixtures are intentionally non-destructive; valid free-form fields are expected to store their exact literal values, not execute SQL. The six cases cover:

| Test case | Assertions |
|---|---|
| Login | Legitimate login succeeds; SQL-like login/password alternatives receive 401; no token or account/role mutation. |
| Admin account POST and login | Literal login/full name persist; only the correct password authenticates that account; unrelated administrator role and row count are preserved. |
| Product and batch POST/PUT | Literal SKU, name and batch code persist; unrelated product/batch records remain unchanged; SQL-like numeric product ID is rejected with 400 and no additional record. |
| Zone and location POST/PUT | Literal code/name values survive creation and update; unrelated zone/location records and row counts are preserved. |
| Placement confirm POST | A valid non-first-ranked location records the reason literally; precisely one movement is written and no movement is written to the first-ranked location. |
| Experiment POST | A MICRO/TUNING experiment records the literal name and implementationVersion in protocol and all 15 scenario runs; the worker reaches terminal status without failed runs before test cleanup. |

Initial execution on 22 December 2026: 6 tests, 0 assertion failures, 2 errors and 0 skips. Four tests passed; the two errors occurred in fixture setup because the PostgreSQL schema allows only one LIVE warehouse (uq_single_live_warehouse). The test class now reuses a single LIVE fixture, uses distinct codes and compares row counts relative to each test's starting state; ranking distances keep the placement fixture first and second regardless of test order. No application or migration change was made. The author subsequently reported that all tests passed after applying the corrected archive on 22 December 2026. The raw retest report, exact totals and updated commit SHA were not supplied; retain this as an author-confirmed verification result.

These cases supplement the existing literal ZoneInputPostgresTest and parameterized catalogue validation cases. They provide targeted SQL injection regression evidence for the tested routes. CSV HTTP injection tests and XSS rendering checks remain separate. The tests must not be pointed at the live AWS deployment.

## Run the validation and SQL injection regressions

With Java 25, Maven and Docker available (or the configured isolated warehouse test PostgreSQL):

```powershell
cd backend
mvn "-Dtest=SqlInjectionPostgresTest" test
mvn "-Dtest=CatalogServiceTest,CatalogInputPostgresTest,ZoneInputPostgresTest,SqlInjectionPostgresTest" test
mvn clean verify
```

Record the test totals, failures, errors and skipped tests, with the tested commit SHA. A skipped PostgreSQL test is not a pass. The reported successful SQL injection retest supports the listed paths. The additional XSS rendering suite below passed its project Vitest run; The author also reported successful execution of the HTTP CSV import suite on 22 December 2026.

## XSS rendering regressions (stage 4 — Verified)

`frontend/src/tests/Nfr3XssRendering.test.tsx` adds nine React Testing Library/Vitest regression cases. Each test asserts that untrusted markup remains literal visible text or an input value, and that no corresponding HTML element or inline event-handler attribute is present in the rendered DOM. The test samples are harmless markers; no external traffic or production instance is involved. Page tests use the real API client but substitute local JSON fixtures at the fetch boundary. Movement history and recommendation tests pass data directly to the real rendering components.

| Case | Rendering paths |
|---|---|
| XSS-01 | Product name and SKU in catalogue table and edit input values |
| XSS-02 | Batch code in awaiting-putaway list; saved batch details and product name |
| XSS-03 | Zone and location codes/names in select options and edit inputs |
| XSS-04 | Movement history batch/product/location labels and override reason |
| XSS-05 | Account login, full name and role action heading |
| XSS-06 | Experiment name, select option, saved protocol and scenario error message |
| XSS-07 | Import job file name, failure reason and row-level error |
| XSS-08 | API-provided upload rejection message passed by the real API client |
| XSS-09 | Recommendation location code and algorithm explanation |

The added tests were type-checked against the project source and all nine DOM assertion sequences passed in a local compatibility harness using React, jsdom and Testing Library. The author then ran the actual project commands on 22 December 2026, supplying the successful Vitest 5.1.1, ESLint and Vite 6.4.6 console output:

```powershell
cd frontend
npm run test -- src/tests/Nfr3XssRendering.test.tsx src/tests/RecommendationCardEscaping.test.tsx
npm run test
npm run lint
npm run build
```

Actual results: targeted Vitest suite **10/10 passed** (2 files); complete frontend suite **82/82 passed** (13 files). ESLint returned 0 errors and 3 React Fast Refresh warnings in ExperimentProgress.tsx, ExperimentResultsTable.tsx and AuthContext.tsx. The TypeScript/Vite production build succeeded (1,784 modules transformed); it emitted non-blocking dependency annotation and chunk-size warnings. The commit SHA of this local run was not provided. No production code, SQL schema, dependencies, or CI pipeline changes were required by this test-only update.

**Limitations:** JSDOM assertions establish literal rendering and absence of parsed markup for the stated UI paths using controlled responses. They do not prove that every possible XSS vector is absent; these tests do not implement a real end-to-end stored-XSS scenario against PostgreSQL or check every browser execution context. Backend HTTP CSV import coverage was subsequently reported as successfully verified by the author. Final input-boundary checks and the final-revision secret scan remain before closing the entire requirement.

## CSV import security regressions (stage 5 — author-confirmed verification)

`backend/src/test/java/com/warehouse/slotting/dataimport/CsvImportSecurityPostgresTest.java` adds ten integration test methods against the real, random-port Spring Boot server and an isolated PostgreSQL schema created by `WarehouseTestDatabase`. The tests use the configured API, security filter, multipart parser, asynchronous import worker, transactions and database constraints. They reuse one LIVE warehouse and unique fixture keys; each successful upload is polled until a terminal state before its row counts and literal stored values are asserted. The test marker strings are non-destructive. No AWS endpoint is contacted.

| ID | Coverage and expected result |
|---|---|
| CSV-SEC-01 | Product name/SKU and file name with punctuation and markup remain literal; replay of the same row skips; conflicting duplicate cannot overwrite data. |
| CSV-SEC-02 | Zone and location codes/names, exact zone lookup and rejection of an unknown reference; unrelated storage row remains unchanged. |
| CSV-SEC-03 | Compatibility group names/codes, exact group lookup during product import, canonical conflict pair, reversed duplicate skip, and rejection of a missing group. |
| CSV-SEC-04 | Batch code, exact SKU resolution in batch/history import, unknown SKU rejection and unchanged quantities when conflicting duplicates are supplied. |
| CSV-SEC-05 | All seven POST import types require authentication (401) and the planner role (403 for operator, manager, business manager, admin); no jobs or products created by denied requests. |
| CSV-SEC-06 | Author can read job progress; another planner and incorrect import type receive 404; unauthenticated and non-planner access rejected. |
| CSV-SEC-07 | Empty file, header-only file, wrong header, unterminated quoted field and malformed UTF-8 rejected with 400 before job creation. |
| CSV-SEC-08 | Blank or overlong filename, missing file/warehouseId, non-numeric warehouse parameter rejected with 400; nonexistent live warehouse yields 404; no job or product created. |
| CSV-SEC-09 | Invalid row isolation: NUL, overlong SKU, invalid numeric/enum values and missing columns reported as row errors; valid surrounding rows imported, invalid rows not written. |
| CSV-SEC-10 | A file one byte above the effective Spring multipart file-size limit returns 413 and creates no job or product. The test reads the actual local application limit; it caps test allocation at 16 MiB for safety, not as a new production limit. |

The current importer parses content and does not rely on filename extension or supplied MIME type as a security boundary. Its original filename is kept as metadata. The test includes a harmless formula-like string to confirm literal data storage; there is no user-data spreadsheet export in the reviewed frontend/API, and formula execution in external spreadsheet applications is outside this import-only verification. This suite is not a load test or a general security audit. It does not measure AWS reverse-proxy upload limits or provide a proof against every injection vector.

No production source, schema, dependencies or API changes were made. Java syntax parsing passed in the preparation environment; Maven, Java 25 and Docker were not available there. The author subsequently reported all requested CSV test runs successful on 22 December 2026; the exact Maven totals, raw console output and tested commit SHA were not supplied. The following commands reproduce the checks with the local test PostgreSQL/Docker available:

```powershell
cd backend
mvn "-Dtest=CsvImportSecurityPostgresTest" test
mvn "-Dtest=CsvImportSecurityPostgresTest,ProductImportPostgresTest" test
mvn clean verify
```

Expected targeted total is 10 tests; combined total is 15 (including five existing import service tests). Record actual totals, zero failures/errors/skips, and tested commit SHA. A skipped database test is not a pass. The final input-boundary regression suite is prepared below. Its execution and final-revision secret scan remain before full NFR3 sign-off.

## Remaining input-boundary regressions (stage 6 — execution pending)

`backend/src/test/java/com/warehouse/slotting/controller/Nfr3InputBoundaryPostgresTest.java` adds nine integration test methods for the remaining declared input boundaries. It starts the real Spring Boot server on a random local port and uses the existing `WarehouseTestDatabase` isolation helper. Only one LIVE fixture warehouse is created; all test records have distinct identifiers. Rejected requests are checked against persisted state using row digests and/or record counts. No production code, SQL schema, dependencies, endpoint signatures, or deployment configuration is changed.

| ID | Coverage and expected result |
|---|---|
| BOUND-01 | Storage zone POST/PUT: required and nonblank code/name, 32/33 and 128/129 character boundaries, invalid/missing access tiers; one-character initial values and the exact maxima accepted. No rows added or changed by rejected requests. |
| BOUND-02 | Location POST/PUT: code 32/33, required fields and positive zone ID, missing/unknown zone, positive volume and weight at 0.001 and 999999999.999, rejected zero/negative/precision overflow, positive integer dimensional range through Integer.MAX_VALUE, distance range 0–99999999.99 and two decimal places, active flag, version required for edit and stale-version conflict. Accepted update increments the version once. |
| BOUND-03 | Occupied location: capacity/weight below occupancy by 0.001 rejected with 409; capacity/weight equal to occupancy accepted without changing occupancy. |
| BOUND-04 | Placement confirmation: missing/non-positive IDs, negative location version, invalid strategy and forecast horizon outside 1–90, missing/blank override reason and 501 characters rejected with 400; 500 characters and forecast horizon 90 accepted, exactly one movement stored and original first-ranked location unchanged. Rejected requests preserve batch/location state. |
| BOUND-05 | Account creation: required login/name/password/role, login 64/65 and name 128/129 characters, ASCII password 8/7 and 72/73 characters, multibyte 72/74 UTF-8 bytes, invalid role, duplicate login. Correct minimum/maximum credentials authenticate; no password/hash exposed in account response. |
| BOUND-06 | Login: blank, missing and overlength login/password plus over-72-byte UTF-8 password rejected; valid login remains possible with no account mutation. |
| BOUND-07 | Experiments: missing/blank/overlength name and implementationVersion, invalid/missing scale/purpose (including prohibited TEST), invalid/missing date. Reject before creating experiment/scenario/run rows; accept 128/64-character maxima in MICRO/TUNING and wait for all 15 runs to finish successfully. |
| BOUND-08 | ABC/XYZ classification: missing/reversed dates, window exceeding 3651 inclusive days, missing/invalid warehouse, one missing ABC share, non-positive/excess-precision shares or total >= 1, non-integral and out-of-range forecastDays. Accept one-day and 3651-day windows, horizons 1 and 90, and shares 0.001 + 0.998. Rejected requests create no classification run. |
| BOUND-09 | Archive, role assignment and deactivation: missing IDs, invalid/missing role and administrator self-demotion/deactivation rejected; legitimate archive, role change and deactivation persist with unrelated administrator unchanged. |

The added Java source passed the syntax parser in the preparation environment. A Maven/Java 25/PostgreSQL integration run is still required; an isolated schema and a skipped test are not a substitute for actually executing the tests. Run with the same test infrastructure used for previous NFR3 stages:

```powershell
cd backend
mvn "-Dtest=Nfr3InputBoundaryPostgresTest" test
mvn clean verify
```

Expected targeted total: nine tests, zero failures, errors or skips. Expected full backend total is 360 if the preceding 351-test suite is unchanged. Record the actual totals and commit SHA. These tests cover the specified boundaries and complement the earlier catalogue, CSV, SQL injection, XSS, RBAC and existing service tests. They do not prove complete absence of every malformed input, security flaw, or browser-specific vector. After successful execution, rerun secret scans on the final committed source and report all reviewed findings before updating the acceptance status in the explanatory note.

## Post-polish follow-up — 24 December 2026

The compatibility-group autocomplete includes a regression test that supplies a harmless markup-like group name and checks that it is displayed as literal text without inserting an HTML element. The remaining group tests cover authorized warehouse-scoped reads, unavailable groups, free-text rejection, clearing and warehouse changes. Existing NFR3 regression tests remained in the full 115-test Vitest suite. The author reported a successful final backend verification and CI/CD. See [post-polish evidence](evidence/ui-polish/README.md). The earlier Gitleaks and Trivy observations still apply only to their recorded revisions/runs; no new local Gitleaks scan or comprehensive vulnerability assessment is asserted here.
