# Backend verification · 2026-12-16

Source: intelligent-warehouse-slotting (21).zip with the OpenAPI update and OpenApiContractTest.
Maven 3.9.11, Corretto 25, PostgreSQL 17.5, JaCoCo 0.8.14. A dedicated PostgreSQL instance was supplied through WAREHOUSE_TEST_DB_URL and its test credentials. The environment loaded mockito-core 5.17.0 explicitly as a JVM agent because dynamic attachment was unavailable. No build thresholds or dependencies changed.

## Results

* Tests run: 327, Failures: 0, Errors: 0, Skipped: 0
* All coverage checks have been met.
* BUILD SUCCESS
* Total time:  44.410 s
* Finished at: 2026-12-16T14:39:36+02:00

| Metric | Covered | Total | Coverage |
|---|---:|---:|---:|
| INSTRUCTION | 15563 | 18545 | 83.92% |
| BRANCH | 1045 | 1410 | 74.11% |
| LINE | 2199 | 2546 | 86.37% |
| COMPLEXITY | 1007 | 1435 | 70.17% |
| METHOD | 598 | 715 | 83.64% |
| CLASS | 170 | 180 | 94.44% |

The Maven gate applies to LINE coverage (80%). See tests.csv for the suite totals and jacoco.csv for per-class counters.

## Contract

34 HTTP method/path pairs were checked against Spring controller mappings. The test also compares JSON property names for BatchResponse, UpdateBatchRequest and both movement filter records. It does not prove every response value or status code. Both YAML copies are identical. OpenAPI 3.0.3 validation passed. Redocly reported one warning for missing license metadata. No license was assumed.

## Concurrent placement

PlacementConcurrencyPostgresTest ran against PostgreSQL. Two simultaneous confirmations attempted to place 6 dm³ and 6 kg each into one location limited to 10 dm³ and 10 kg. One succeeded, the other returned STALE_RECOMMENDATION. Retrying with a current version triggered both capacity checks. Final occupancy was 6 dm³ and 6 kg, with one recorded movement.

## Reproduce

From backend, run `mvn clean verify` with Java 25 and either Docker or an isolated PostgreSQL test database configured as in CI. Confirm that no database tests were skipped. Open target/site/jacoco/index.html after the build.
