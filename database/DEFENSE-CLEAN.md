# Realistic synthetic defense dataset

## Scope and safety

This is an isolated transformation of the *audited* local defense database
(`warehouse_slotting_defense`, 27 December 2026), not a migration or a production seed.
It is intended for demonstration and does not replace the data or evidence used in
the QA cycle, SI3 study or LARGE experiments. All measurements and demand are
illustrative synthetic data, not records of an actual company.

| Component | Original QA / defense | Clean demonstration |
|---|---|---|
| Compose project | warehouse-defense | warehouse-defense-clean |
| Container | warehouse-slotting-defense-db | warehouse-slotting-defense-clean-db |
| Database | warehouse_slotting_defense | warehouse_slotting_defense_clean |
| Local PostgreSQL port | 5435 | 5436 |
| Backend / frontend (suggested separate instances) | 8082 / 5174 | 8083 / 5175 |
| Persistent volume | existing defense volume | warehouse_defense_clean_data |

The script reads a custom-format backup from the original database, checks its
archive table of contents, saves it outside the repository and calculates SHA256.
It restores the backup only into a verified empty dedicated target. The target uses
the existing `database/init/01-init-roles.sh` and the current project's local
`.env` credentials. No Flyway migrations, application files, original fixture
scripts, or research files are overwritten. The full database backup contains
account password hashes and should remain private. Do not commit it or upload it
to GitHub.

The transform checks the expected audited catalog, warehouse, zones, locations,
batch and movement IDs and other audited fields, demand aggregates and empty
dependent tables. It deliberately refuses changed data, existing target containers
or volumes, and nonmatching database/administrator identities. The cleanup and all
baseline assertions are in a single transaction. Original data is never deleted
or modified by this workflow. If source data has changed since the audit, do not
relax the guards: re-audit and review the revised transformation.

## Preparation (Windows PowerShell 5.1)

1. Extract the archive into the project root (not into a nested directory).
   Start Docker Desktop. Ensure the original defense DB container is running
   and the local `.env` matches the existing defense database configuration.
   Do not run any legacy seed loaders or perform new UI mutations before the
   snapshot. Prefer a fresh PowerShell session to avoid stale environment overrides.

   ```powershell
   cd C:\intelligent-warehouse-slotting
   docker ps --format "table {{.Names}}\t{{.Ports}}"
   git status --short
   ```

2. Prepare the clean target. Do not launch its backend until this completes.

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File "database/scripts/prepare-defense-clean.ps1"
   ```

   Successful output includes `CLEAN_BASELINE_VALIDATION_PASSED`,
   `CLEAN_DATA_COMMITTED` and the private evidence directory under
   `%USERPROFILE%\warehouse-defense-backups\<run-id>`.
   Save `backup-manifest.txt` and `load-validation.log`; keep the dump private.
   The log prints the actual inclusive classification window and the expiry pair.

3. Independently validate the baseline on the same UTC day, before UI placement or
   import operations (read-only).

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File "database/scripts/verify-defense-clean.ps1"
   ```

   Expected: 33 products, 7 zones, 42 active locations, 26 placed batches,
   15 awaiting, 26 import movements, 2 compatibility groups, 1 conflict,
   2454 daily demand rows, zero occupancy drift, 16 empty locations,
   2836.007 / 13870 dm3 total volume (20.45%). DF-02 is full, ST-03 has
   60 dm3 used and ST-01 is empty. The SQL assertions check capacity, dimensions,
   compatibility, batch totals and movement consistency. Validation must pass
   before connecting the application.

4. In IntelliJ, duplicate the existing defense backend run configuration. Keep
   the existing DB role credentials and JWT settings, set only:

   ```text
   DB_URL=jdbc:postgresql://localhost:5436/warehouse_slotting_defense_clean
   SERVER_PORT=8083
   ```

   Alternatively, from a *new* PowerShell window:

   ```powershell
   cd C:\intelligent-warehouse-slotting
   Get-Content .env | ForEach-Object {
       if ($_ -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
           [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
       }
   }
   $env:DB_URL = 'jdbc:postgresql://localhost:5436/warehouse_slotting_defense_clean'
   $env:SERVER_PORT = '8083'
   cd backend
   mvn spring-boot:run
   ```

   Ensure Flyway and Tomcat start successfully. Do not display credentials.
   If port 8083 is in use, use another free port consistently. Existing backend
   and QA configuration are unchanged.

5. Start Vite in another PowerShell window:

   ```powershell
   cd C:\intelligent-warehouse-slotting\frontend
   $env:VITE_API_PROXY_TARGET = 'http://localhost:8083'
   npm run dev -- --port 5175 --strictPort
   ```

   Open http://localhost:5175 and sign in with the same existing demo accounts.
   The clone retains user rows/password hashes, roles, and strategy configurations.

## Data changes

- Retain 24 realistic grocery, cleaning, and warehouse-supply products unchanged.
  Correct nine fixture SKUs and diversify their packed dimensions, weights and shelf
  life. Preserve IDs and names. Remove the unreferenced test-only product #34.
- Rename warehouse #1 and three storage zone codes to FWD, RSV, DSP. Keep all existing
  location IDs, codes, geometry, distances, tiers, capacities.
- Rename compatibility groups DRY-FOOD and HOUSEHOLD-CHEM; assign all 24 grocery
  products to the food group and five household cleaners to the chemical group.
  Four warehouse supplies remain ungrouped. Keep the existing conflict.
- Preserve 37 realistic original batches (#3–39), their dates, and their movements.
  Rename the two detergent lots (#1–2), preserving 150 and 60 dm3 of occupied volume.
- Remove ten audited QA/ad hoc lots (#42–51) *only in the clone*, along with the three
  associated movements (#27–29); this clears ST-01. Retain all 26 original import
  movements. Create no fabricated movement history.
- Refresh the pair of awaiting oats lots (#40–41): 12 units each, 37.800 dm3 and 15.600 kg,
  receiving date equal to the load date (UTC), expiry +5 and +90 days. Codes are
  IN-GRC-OATS-1250-YYYYMMDD-01 and -02. They replace the obsolete demo pair.
- Regenerate 90 completed UTC days of synthetic outbound demand (yesterday and 89
  preceding days), 2454 positive daily rows. Stable, variable, and intermittent
  patterns use deterministic formulas, varying pick counts and quantities per pick.
  The actual ABC/XYZ class is calculated by the application, not pre-seeded.
- Maintain the existing modest capacity occupancy; no new bulk stock is added.
  Other incoming and placed batch dates remain as audited. The pair is date-relative
  to loading, not automatically refreshed every day.

## Demonstration smoke checks

1. Products: 33 products, realistic SKU prefixes GRC/HHC/SUP, no DEMO or TEST SKU.
2. Locations/Dashboard: warehouse #1, DF-02 full, ST-03 partially occupied,
   ST-01 empty; 42 locations, about 20.45% total volume utilized.
3. Compatibility groups: verify Dry Food vs Household Cleaning Products conflict.
4. Sign in as planner. In ABC/XYZ choose warehouse 1 and the inclusive dates from
   the preparation log. Use default shares 0.8 / 0.15; optionally forecast 14 days.
   Run classification through the UI. Verify 33 products with classes; compare
   stable, variable and intermittent products. The synthetic calculation was modeled
   to produce all nine combinations for 2026-12-27; actual UI results are authoritative.
5. Sign in as operator. In Awaiting putaway, find the two oats lots by SKU and suffix.
   Compare Weighted Score and shelf-life factor without committing either first.
   Check the ranking explanation and verify detergent-occupied cells are excluded
   for groceries when otherwise feasible. Confirm one lot when ready to test placement;
   check the new movement and corresponding occupancy update.
6. Choose an appropriate reserved incoming lot for the actual defense. The strict
   baseline check will no longer match after a placement, import or catalog edit;
   this is intentional. Use the regular read-only data audit for later inspection.
   Do not rerun `load-defense-data.ps1` or the legacy SQL fixtures against the clean
   stand. They use the old names and are retained for reproducibility.

## Stop, return to old stand, or recover from a failed preparation

To stop the new stand without deleting anything:

```powershell
docker compose -p warehouse-defense-clean -f docker-compose.defense-clean.yml stop
```

To resume it later, use `docker compose -p warehouse-defense-clean -f docker-compose.defense-clean.yml up -d --wait`.
Keep the original backend URL (5435/warehouse_slotting_defense) and original UI
for access to original QA records. Switching the backend configuration back is
sufficient; no database restore is necessary.

The preparation script is intentionally one-time, not destructive or idempotent.
On failure, retain the log, original backup and target volume, and investigate.
The SQL transaction will roll back on an error before COMMIT; the earlier restore
may remain available in the target. Do not automatically delete the target or any
original volume. To repeat from a fresh target after diagnosing the issue, first
explicitly choose to discard the *clean stand only*, saving any new data you need.
Do not use a generic `docker compose down -v` or `docker volume prune`.
If the original audited database has changed, obtain a new audit rather than
blindly resetting it.

Do not commit passwords, .env, private dumps, or raw logs with credentials.
Only the new compose file, this guide, scripts and SQL are intended for Git.
