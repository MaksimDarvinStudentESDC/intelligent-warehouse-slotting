# Backend test suite consolidation — verification evidence

Date: 23 December 2026.

The objective was to reduce the previous 403-test backend suite to 370–380 tests while retaining at least 80% coverage and the tested behavior. The updated suite executes **380 tests**. No production source, API, database migration, CI workflow or Maven JaCoCo gate was changed. Seven test files changed, with 11 redundant standalone tests removed and 12 fewer individual test methods through consolidation of related assertions. See [scenario mapping](scenario-mapping.md).

## Results

| Metric | Previously validated | Consolidated suite |
| --- | ---: | ---: |
| JUnit tests discovered and executed | 403 | 380 |
| Passed | 403 | 380 |
| Failures / skips | 0 / 0 | 0 / 0 |
| Line coverage | 92.02% (2514 / 2732) | 92.02% (2514 / 2732) |
| Branch coverage | 81.55% (1229 / 1507) | 81.55% (1229 / 1507) |
| Instruction coverage | 92.34% | 92.34% |
| Focused suite | N/A | 45 / 45 passed |

All JaCoCo project-level and individual class counters match the previous caching-layer verification. The per-source-line instruction and branch counter values in the XML reports also match exactly. Source checksums confirm changes only in seven test files; the application sources and POM are identical. These metrics establish unchanged measured structural coverage, not mathematical equivalence of every test fixture or a guarantee of defect detection.

All security, API error handling, PostgreSQL integration, concurrency, caching, simulation, KPI and performance-bound test classes were left unchanged. One full-sort parity test class was expanded with a limit of 2. Existing historical test evidence stays intact.

## Execution

Both baseline and new verification snapshots were built from Java 25 sources with the existing runtime/test artifact set and Spring Boot-managed cache dependencies. The consolidated suite was compiled from scratch using Corretto Java 25.0.5.1 and executed with JUnit Platform Console Launcher 1.12.2, PostgreSQL 17.5, Flyway migrations in isolated test schemas, and JaCoCo agent/CLI reports. No tests were skipped. The new full-suite run took 55.126 seconds in this environment; the baseline took 51.833 seconds. Fewer methods do not imply faster end-to-end test execution; database integration tests are unchanged.

The workspace run is not Maven/Surefire or CI. Confirm with the existing project command (Docker must be available unless the dedicated external test database override is used):

```powershell
cd backend
mvn clean verify
```

The existing POM enforces an 80% line coverage gate. Do not remove historical reports or overwrite the 403-test baseline.

## Evidence files

- `scenario-mapping.md`: removed and consolidated scenarios and corresponding retained checks.
- `tests.csv`, `test-counts-by-class.csv`, `test-summary.txt`: actual consolidated JUnit results and count changes.
- `coverage-comparison.csv`, `jacoco.csv`, `jacoco.xml`: actual coverage comparison and new full report.
- `source-sha256.txt`: fingerprints of compiled source and resource snapshot (not a Git commit hash).
