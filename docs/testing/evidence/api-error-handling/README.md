# API error handling verification — 23 December 2026

## Scope and reproducibility

Base source: `intelligent-warehouse-slotting (11)(4).zip` with the API error handling
update. The complete backend source and OpenAPI file hashes are stored in
`source-sha256.txt`. No dependency, database schema, deployment configuration or
frontend source changes were made.

The backend was compiled with Amazon Corretto Java 25.0.5.1 using `javac --release 25 -parameters`.
The original archive's packaged runtime libraries were used together with the test
dependency versions identified in its Surefire evidence. Tests were executed with
JUnit Platform Console 1.12.2, including Spring Boot 3.5.7 / Spring MVC 6.2.12 and
Spring Security 6.5.6. A separate disposable PostgreSQL 17.5 instance was started
locally for database tests using the existing `WAREHOUSE_TEST_DB_*` environment
interface. Flyway migrations V1–V9 ran in test schemas. Mockito was loaded as an
explicit JVM agent and JaCoCo 0.8.14 recorded backend coverage. No source or thresholds
were adjusted to obtain these results.

Maven dependency resolution was unavailable in the verification workspace. This
is a real full JUnit run and JaCoCo CLI report, **not** a Maven Surefire/verify or
CI run. Re-run the normal `mvn -B -ntp clean verify` workflow on an updated checkout,
with Docker or the configured isolated test database, before publishing a release.

## Results

- Tests: **395** across **55** test classes.
- Failures: **0**.
- Errors: **0**.
- Skips: **0**.
- JUnit Console elapsed: 49.881 seconds (test suite time).
- PostgreSQL tests ran, not skipped.
- Both OpenAPI YAML copies are byte-identical.
- OpenAPI 3.0 official JSON schema validation: 0 violations
  (https://spec.openapis.org/oas/3.0/schema/2024-10-18).
- Contract test: all 34 documented HTTP method/path pairs match the controllers;
  all documented 4xx/5xx responses reference the unified error envelope.

| Metric | Covered | Total | Coverage |
|---|---:|---:|---:|
| LINE | 2499 | 2718 | 91.94% |
| BRANCH | 1222 | 1501 | 81.41% |
| INSTRUCTION | 17775 | 19264 | 92.27% |
| METHOD | 671 | 742 | 90.43% |
| CLASS | 178 | 184 | 96.74% |
| COMPLEXITY | 1185 | 1517 | 78.11% |

Measured line coverage exceeds the project's 80% Maven gate. The Maven goal itself
must still be checked in the normal build/CI environment. `tests.csv` is derived
from the actual JUnit XML report; `jacoco.csv` and `jacoco.xml` are JaCoCo outputs.
The evidence hashes identify the source tree tested; they are not a Git commit SHA.

## Functional checks

- Business 400/404/409 responses preserve public messages (including
  `STALE_RECOMMENDATION`).
- Malformed JSON, missing/invalid parameters, Bean Validation and multipart errors
  use a consistent envelope without exposing submitted values or raw parser details.
- 405 keeps Allow, 406 and 415 preserve their status, 413 reports payload limits.
- Handled unexpected 500 responses are sanitized and logged with an occurrence ID.
- Spring Security 401/403 responses share the envelope and preserve Bearer
  challenges; test assertions check that JWT decoder details are absent.
- Existing warehouse structure validation still exposes safe field names in
  the public message, preserving usability in the unchanged frontend.
- Existing PostgreSQL and controller tests pass; the scope of the API contract
  remains 34 operations.

See [API error handling](../../../api/error-handling.md) for the contract and
commands to reproduce verification.
