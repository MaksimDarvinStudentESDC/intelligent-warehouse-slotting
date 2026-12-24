# Local demo data

Follow the [local setup guide](../docs/development/local-setup.md) to configure `.env`, start PostgreSQL and launch the matching backend. Existing migrations are unchanged.
Use only on a local demo database. Stop other writers and do not run the loader concurrently.

## Test environment (recommended)

1. Start `docker compose -p warehouse-init-test -f docker-compose.init-test.yml up -d`.
2. Start the test backend with `DB_URL=jdbc:postgresql://localhost:5434/warehouse_slotting` and `SERVER_PORT=8081`, with the configured database credentials and JWT secret. Confirm Flyway migrations through V9 and the URL in the logs. Stop the development backend if uncertain about routing.
3. From repository root run `powershell -NoProfile -ExecutionPolicy Bypass -File database/scripts/load-demo-data.ps1`.
4. In the frontend PowerShell terminal set `$env:VITE_API_PROXY_TARGET = "http://localhost:8081"` before `npm run dev`.

For the normal development environment use `-Environment Development` only on a dedicated demo database, with backend port 8080 and database port 5433. For the full Docker stack, start it with `docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d` to publish those ports on loopback. The script asks for confirmation. Existing conflicting fixtures can cause a rollback; do not delete data to force success.

## Local demo accounts

The loader creates `demo_operator`, `demo_manager` and `demo_planner` with independently generated passwords. It prints a password once, after the corresponding account has been committed. Save the credentials locally. PostgreSQL stores BCrypt hashes, and existing accounts keep their passwords, roles and activation status.

Use `-AccountsOnly` to prepare accounts without running the warehouse fixtures or classification. The full loader asks for the existing planner password if it needs to run classification and the planner account already exists. The accounts are committed before loading the warehouse fixtures, so their passwords remain valid if a later fixture fails.

For the containerized local demo on port 5173, add `-Environment Development -ApiBaseUrl http://127.0.0.1:5173` to send classification requests through Nginx. Reserve the demo accounts for local demo databases.

## Expected on a fresh migrated demo database

One warehouse, seven zones, 42 locations, nine products, 66 outbound rows (10,000 picks), 14 incoming batches, two placed batches and two import movements, two compatibility groups and one conflict, three demo accounts. ST-03 has 60/150 dm3 occupied; DF-02 has 150/150 dm3 occupied. AX conflicts with BX stock. Classification uses the fixed historical window 2026-11-21 through 2026-11-30, independent of installation date. Shelf-life dates are relative to initial seed execution and are not refreshed on rerun.

## Repeat run

The role initialization script runs only on a fresh PostgreSQL volume. Do not remove the main development volume. The loader was designed for Flyway V6 or later; the current source uses V1–V9. It requires a running backend connected to the selected database.

Run the same command twice. Existing fixture rows are preserved; the loader skips classification if that warehouse/window already exists. This is not a reset tool. Existing user edits and expired batches are not reverted. SQL commits before API classification, so if API fails, fix the backend and rerun. No claim of atomicity across SQL and HTTP.

## Optional performance data

Only after base demo loading, on a dedicated test database, edit target_count in `seeds/performance_data.sql` to 100, 200 or 1000. Run in ascending order. From root:

```powershell
Get-Content -Raw database/seeds/performance_data.sql | docker exec -i warehouse-slotting-init-test-db sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

Not part of standard demo loading.
