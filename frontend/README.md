# Warehouse Slotting Frontend

## Start

Use Node.js 24 (tested with 24.13.0). From `frontend/`:

```bash
npm ci
npm run dev -- --port 5173 --strictPort
```

Vite runs at http://localhost:5173 and proxies `/api` to http://localhost:8080. Set `VITE_API_PROXY_TARGET` for a different backend. Sign in with an active account. For the isolated demo, follow the [root quick start](../README.md) and set `$env:VITE_API_PROXY_TARGET = "http://localhost:8081"` before `npm run dev` in the same PowerShell session. Restart Vite after changing the target. For ECONNREFUSED, verify the backend is listening on the selected port.

Before starting Vite, stop any running Compose frontend from the repository root (`docker compose stop frontend`). Vite uses strict port binding to prevent accidentally opening an older Docker frontend on port 5173. For the isolated demo, the backend must use port 8081 and PostgreSQL port 5434. If demo login fails but an older account works, check the active backend and database before changing credentials. See the [root troubleshooting guide](../README.md#troubleshooting-and-checks).

## Implemented

- Role-aware navigation, tab-scoped JWT session restoration via /api/auth/me, and guarded routes.
- Receive-batch form with validation and real batch registration and recommendation requests.
- Weighted Score selected by default; B1 and B2 selectable before registration. The API default remains B1.
- Ranked cards with strategy-specific distances, explanations, available volume/weight and projected remaining capacity. Weighted cards include normalized factors, contributions, total and missing-data notices.
- Placement confirmation using batch ID, location ID and location version; receipt and location-query invalidation on success.
- Recoverable placement conflicts allow operator-triggered refresh for the same batch and explicit reselection. Recommendation retrieval failures can be retried without registering again.
- Location listing with a free-volume filter and filtered, paginated movement history; loading, empty and error states.

- Readable API errors, including duplicate batch codes (409) and unknown products (404); other missing resources retain a generic message.

- Product selection uses GET `/api/products`. Pending batches can be reopened and edited.
- Products: searchable compatibility-group autocomplete for create/edit; only the selected group's ID (or null) is submitted. The same warehouse's groups are loaded through an authenticated Planner-only GET endpoint.
- Supported tables have ascending/descending header sorting, with natural text ordering and numeric comparison; filters and underlying results are preserved. Movement history and constraint violations retain their existing server pagination.
- ABC share A/B information icons explain cumulative pick-count thresholds. Hover, keyboard focus or touch/click opens help; Escape or outside action dismisses it.
- Warehouse structure: after a successful creation, the appropriate form returns to New zone/New location; a new location retains the chosen zone but resets other fields. Existing records are edited only after explicit selection.
- Selecting an alternative requires an override reason. Movement history retains the reason.
- Import, experiment comparison and the latest experiment summary are available according to [role permissions](../docs/rbac.md).

## Verification

The [PostgreSQL test](../docs/testing/evidence/p0-backend/README.md) verified concurrent confirmation. A subsequent [SI3 usability assessment](../docs/testing/evidence/SI3-session.md), dated 24 December 2026, found that both independent general users met the 4/5 threshold (2/2; 9/10 unassisted answers). One needed a hint on missing-expiry handling. This is limited usability evidence, separate from automated tests and deployment checks. See [post-polish release evidence](../docs/testing/evidence/ui-polish/README.md) for the later regression and reported CI/CD verification.

## Existing checks

Run `npm run lint`, `npm run format:check`, `npm run build`, and `npm run test`. Use `npm run format` to apply formatting. Install Chromium with `npx playwright install chromium`, then run `npx playwright test` (some scenarios use mocked API responses). Playwright launches Vite on http://127.0.0.1:4175 with strict port binding and `reuseExistingServer: false`; ordinary development remains on 5173.

Post-polish local regression: 115/115 Vitest tests in 18 files, 26/26 Playwright desktop/mobile executions, successful production build and zero ESLint errors (three existing warnings). The build reported two Zod comment annotation warnings and a 533.61 kB minified JavaScript chunk. A separate complete Prettier run was not recorded. See the [current release follow-up](../docs/testing/evidence/ui-polish/README.md) and [earlier release evidence](../docs/testing/evidence/final-release/README.md).

See [architecture](../docs/architecture/frontend-architecture.md) and [requirements traceability](../docs/requirements/recommendation-traceability.md).

## Additional screens

Product catalog, CSV import, ABC/XYZ classification, strategy comparison, constraint violations, user administration and the location utilization dashboard are available according to role permissions.
