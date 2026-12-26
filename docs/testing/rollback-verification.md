# Placement transaction rollback verification

Requirement: US1.5 / US5.3 (atomic batch placement). Test: [PlacementRollbackPostgresTest](../../backend/src/test/java/com/warehouse/slotting/service/PlacementRollbackPostgresTest.java).

## Test design

The fixture uses the existing WarehouseTestDatabase utility and starts the actual Spring application with PostgreSQL. All data and the failure trigger are confined to its isolated test schema/container; no migration or production code is changed.

1. Insert an awaiting batch (6 dm³, 6 kg) and an empty feasible location (10 dm³, 10 kg).
2. Record the original location version.
3. Add a test-only AFTER INSERT trigger on stock_movements. The trigger checks that the batch status, location and occupancy changes are already visible in the transaction, then raises a marked PostgreSQL exception.
4. Call the actual transactional PlacementService.confirm method. Verify the marked exception reached the caller; an earlier unrelated failure must not satisfy the test.
5. Read the database independently: volume and weight remain zero, location version is unchanged, batch status remains awaiting_putaway, current_location_id and placed_at remain null, no stock movement exists for the batch.
6. Remove the trigger and retry the very same request. Verify the batch is placed, occupancy is 6 dm³ / 6 kg, and exactly one movement exists.

This deliberately tests an unexpected persistence failure, not RecordedConstraintViolation, whose noRollbackFor handling intentionally retains a rejection log before placement writes occur.

## Execution

Status: **implemented, execution pending** (18 December 2026). The review environment has Java 21, no Maven, no PostgreSQL client or Docker. The new test was not compiled or executed there. The 16 December report with 327 passing backend tests predates this test and must not be updated until a fresh run.

On a development machine with Java 25, Maven and Docker running, from backend:

```powershell
java -version
mvn -version
mvn "-Dtest=PlacementRollbackPostgresTest,PlacementConcurrencyPostgresTest" test
```

Alternatively use the isolated WAREHOUSE_TEST_DB_URL / USER / PASSWORD environment as configured in the existing GitHub Actions backend job. Do not use a production database. Examine target/surefire-reports for the two specific cases and insist on 0 failures, 0 errors, 0 skipped. The database helper can skip tests if Docker is unavailable.

Then run `mvn clean verify` for the final candidate and retain the CI run URL, full SHA and Surefire/JaCoCo artifacts. Only after a passing, non-skipped run should the two traceability documents and final Testing Report mark rollback as verified.


## P1.9 restoration — 26 December 2026

The author reported that the rollback test and this document were absent from main at `e91ab3609be0204f15b05d41ec22d2d95a68e2b1`. This package restores the existing test design, not an observed passing execution. The known concurrency results and the 25 December regression are not proof of this particular rollback scenario. Compile and execute on Java 25 with isolated PostgreSQL; retain the exact test report and verified revision before changing its status. This is transaction rollback, not deployment rollback or database backup recovery.


## P1.9.5 final rollback result

The 26 December 2026 final candidate `67ee81049b0112d24ecd00ac54596a377a3e0088` passed PlacementRollbackPostgresTest (1 test; zero failures, errors and skips). See the [final result and evidence](traceability/rollback-final-result.md). The earlier execution-pending statement is historical, not the current result.

