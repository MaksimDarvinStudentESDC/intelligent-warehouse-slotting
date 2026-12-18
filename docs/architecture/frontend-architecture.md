# Frontend architecture

React 19 / TypeScript / Vite SPA with React Router, TanStack Query, React Hook Form and Zod. `App.tsx` provides navigation and route guards; `context/permissions.ts` defines route access. Authentication uses an in-memory JWT; the API client attaches Bearer authorization. Backend authorization remains authoritative.

| Layer | Components |
|---|---|
| Pages | ReceiveBatchPage, LocationsPage, MovementHistoryPage |
| Presentation | MovementHistoryTable, RecommendationCard, ScoreBreakdown, shared UI controls |
| Services | batchService, placementService, movementService, apiClient |
| Contracts | types/api.ts |

ReceiveBatchPage registers a batch, fetches ranked candidates, submits the selected version and renders the placement receipt. A successful mutation invalidates location queries. Movement history fetches on mount, keys queries by applied filters and page, and disables retries. Draft filters are separate from applied filters; calendar dates convert from local midnight to ISO instants, with the upper bound at next-day midnight. Reset restores warehouse 1, size 20 and page 0. Navigation is shared between desktop and mobile.

See [RBAC](../rbac.md) and [user flows](user-flows.md). Operators select products from the catalog. Planners import CSV data. Authorized roles can compare experiments. The receiving page explicitly sends weighted_score by default; B1 and B2 are selectable before registration. The API default remains nearest_feasible. The selected strategy is retained for retries and refreshes. Expiry equal to receiving date may pass frontend validation but is rejected by backend. Raw history error formatting remains a known UI limitation.

## Recommendation presentation

RecommendationCard renders the backend rank, distance, strategy-specific explanation and capacity snapshot for all strategies. ScoreBreakdown displays weighted factors and contributions rounded to three decimals, with neutral-factor notices when data is missing. Baselines do not display a weighted score. Capacity is not reserved by ranking; confirmation rechecks it. Recoverable conflicts require manual refresh and reselection; terminal conflicts block further confirmation. Registration errors are mapped to user-facing notices by apiClient.
