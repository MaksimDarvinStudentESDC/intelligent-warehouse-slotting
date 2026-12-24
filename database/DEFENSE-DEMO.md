# Isolated defense environment

This dedicated environment uses container `warehouse-slotting-defense-db`, a separate Compose volume and database `warehouse_slotting_defense` on port 5435. Existing development databases on 5433 and 5434 can remain running. Keep the configured root `.env` file with local PostgreSQL settings.

## Start

1. From the repository root, start PostgreSQL:

   ```powershell
   docker compose -p warehouse-defense -f docker-compose.defense.yml up -d --wait
   ```

2. Start a separate backend with the existing database credentials and JWT configuration. In IntelliJ, duplicate the existing run configuration and set:

   ```text
   DB_URL=jdbc:postgresql://localhost:5435/warehouse_slotting_defense
   SERVER_PORT=8082
   ```

   If using PowerShell, load `.env` into the process as described in the [local setup guide](../docs/development/local-setup.md), set the same variables, and run `mvn spring-boot:run` from `backend/`. Wait for Flyway and Tomcat to start successfully.
3. From the repository root, load the defense data:

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File database/scripts/load-defense-data.ps1
   ```

4. In a separate PowerShell terminal in `frontend/`, run:

   ```powershell
   $env:VITE_API_PROXY_TARGET = 'http://localhost:8082'
   npm run dev -- --port 5174 --strictPort
   ```

   If dependencies are not installed, run `npm ci` first. Open the [demo](http://localhost:5174). The local accounts are `demo_operator`, `demo_planner`, `demo_manager` and `demo_admin`. The loader generates an independent password for each new account and prints it once. The Users page is available to `demo_admin`.

To add only the administrator to an existing defense environment:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File database/scripts/load-defense-data.ps1 -AdminOnly
```

The password is printed only for a newly created administrator. Existing account passwords, roles and statuses are preserved.

Before additional imports, the fixture baseline contains 33 products, seven zones, 42 locations, 26 placed batches, 15 awaiting batches and 661 demand-history rows. Rerunning on the same day reuses existing batches. The paired oat batches for shelf-life comparison receive new codes on a subsequent day.

## Main demonstration

- As `demo_operator`, locate `OAT-DEMO-…-S05` and `OAT-DEMO-…-L90` in Awaiting putaway (the loader prints their exact codes). Compare the shelf-life factor for the same feasible location before confirming placement.
- Confirm one batch and show the new Movement history row. As `demo_manager`, show warehouse and zone occupancy.
- As `demo_planner`, run ABC/XYZ for warehouse 1 over 1 October–30 November 2026. A fresh database requires classification to be executed in the UI first. Experiments from other environments are not copied.

## Optional CSV import demonstration

As `demo_planner`, open Data import, choose warehouse 1 and upload the following files from `database/demo-import/` one at a time, waiting for each operation to complete. IMP-prefixed SKUs and codes identify this import.

| File | UI data type | Data rows |
| --- | --- | ---: |
| `01-compatibility-groups.csv` | Compatibility groups | 2 |
| `02-compatibility-conflicts.csv` | Compatibility conflicts | 1 |
| `03-zones.csv` | Zones | 1 |
| `04-locations.csv` | Locations | 3 |
| `05-products.csv` | Products | 6 |
| `06-incoming-batches.csv` | Batches | 5 |
| `07-outbound-history.csv` | Outbound history | 45 |

For a short demonstration, import files 01–02 in advance, import 05 during the defense and show the new products. To demonstrate receiving, import 06 after 05 and inspect Awaiting putaway as `demo_operator`.

For classification of the imported assortment, use 1–10 December 2026.
