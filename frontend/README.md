# Warehouse Slotting Frontend

## Start
Requires Node.js 20.19+ or 22.12+. From `frontend/`:

```bash
npm ci
npm run dev
```

Vite runs at http://localhost:5173 and proxies `/api` to http://localhost:8080. Set `VITE_API_PROXY_TARGET` for a different backend. Sign in with an active account.

## Implemented
- Role-aware navigation, in-memory JWT and guarded routes.
- Receive-batch form with validation and real batch registration and recommendation requests.
- Weighted Score selected by default; B1 and B2 selectable before registration. The API default remains B1.
- Ranked cards with strategy-specific distances, explanations, available volume/weight and projected remaining capacity. Weighted cards include normalized factors, contributions, total and missing-data notices.
- Placement confirmation using batch ID, location ID and location version; receipt and location-query invalidation on success.
- Recoverable placement conflicts allow operator-triggered refresh for the same batch and explicit reselection. Recommendation retrieval failures can be retried without registering again.
- Location listing and filtered, paginated movement history; loading, empty and error states.

## Remaining limitations
- Product selection uses a numeric ID until GET `/api/products` is implemented.
- Override reason capture and audit linkage are not implemented. Selecting a different feasible location is supported.
- Import and comparison routes remain placeholders. Experiment and KPI integration are pending.
- Expiry equal to receiving date passes client validation but is rejected by registration on the backend.
- Real concurrent PostgreSQL placement and formal usability/performance acceptance remain unverified.

## Existing checks
`npm test`, `npm run build`, and `npx playwright test` (with browser dependencies installed). No new execution is claimed by this documentation update.

See [architecture](../docs/architecture/frontend-architecture.md) and [requirements traceability](../docs/requirements/recommendation-traceability.md).
