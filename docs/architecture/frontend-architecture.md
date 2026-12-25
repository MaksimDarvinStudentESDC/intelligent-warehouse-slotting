# Frontend architecture

React 19 / TypeScript / Vite SPA with React Router, TanStack Query, React Hook Form and Zod. `App.tsx` provides navigation and route guards; `context/permissions.ts` defines route access. Authentication uses a token in memory plus tab-scoped sessionStorage; restore checks /api/auth/me. The API client attaches Bearer authorization and handles structured API errors. Backend authorization remains authoritative.

| Layer | Components |
|---|---|
| Pages | HomePage, LoginPage, ReceiveBatchPage, LocationsPage, MovementHistoryPage, ClassificationPage, ProductCatalogPage, ProductImportPage, CompareStrategiesPage, ConstraintViolationsPage, UserAdministrationPage |
| Presentation | MovementHistoryTable, RecommendationCard, ScoreBreakdown, WarehouseStructurePanel, CompatibilityGroupSearch, SortableHeader, InfoTooltip, shared UI controls |
| Services | apiClient, authService, batchService, placementService, movementService, locationService, productCatalogService, warehouseStructureService, experimentService, userAdministrationService |
| Contracts | types/api.ts, typed service DTOs |
| Table utilities | utils/tableSort.ts (copy-on-sort, numeric and natural string comparator, missing values last) |

ReceiveBatchPage registers a batch, fetches ranked candidates, submits the selected version and renders the placement receipt. A successful mutation invalidates location queries. Movement history fetches on mount, keys queries by applied filters and page, and disables retries. Draft filters are separate from applied filters; calendar dates convert from local midnight to ISO instants, with the upper bound at next-day midnight. Reset restores warehouse 1, size 20 and page 0. Navigation is shared between desktop and mobile.

See [RBAC](../rbac.md) and [user flows](user-flows.md). Operators select products from the catalog. Planners import CSV data. Authorized roles can compare experiments. The receiving page explicitly sends weighted_score by default; B1 and B2 are selectable before registration. The API default remains nearest_feasible. The selected strategy is retained for retries and refreshes. Expiry equal to receiving date may pass frontend validation but is rejected by backend. Shared error parsing provides readable notices; backend authorization and validation remain authoritative.

## Recommendation presentation

RecommendationCard renders the backend rank, distance, strategy-specific explanation and capacity snapshot for all strategies. ScoreBreakdown displays weighted factors and contributions rounded to three decimals, with neutral-factor notices when data is missing. Baselines do not display a weighted score. Capacity is not reserved by ranking; confirmation rechecks it. Recoverable conflicts require manual refresh and reselection; terminal conflicts block further confirmation. Registration errors are mapped to user-facing notices by apiClient.

## Query state and verification

The location dashboard computes weighted utilization totals independently of display filters. A successful placement invalidates location queries; a rejected placement does not. Experiment summaries select the latest completed validation. The receiving flow supports resuming and editing an awaiting batch, then obtaining a fresh ranking. See [post-polish release checks](../testing/evidence/ui-polish/README.md): 115 Vitest and 26 Playwright executions, including accessibility, auth, role denial, product catalogue and receiving scenarios; browser tests are not all full-stack tests.

## Table interaction and form safety

`SortableHeader` uses semantic header buttons and `aria-sort` for the active column. `useTableSort` and `sortRows` sort a copied array using a numeric, case-insensitive natural text comparator and deterministic tie-breaks where supplied. Missing or non-finite numeric values stay last in both directions. Sorting is local to already loaded results, not a new API request. Location filters and the warehouse-wide utilization aggregate remain independent; the total row stays fixed. The supported columns and excluded paginated tables are specified in [user flows](user-flows.md#sortable-tables).

`InfoTooltip` provides focusable, hoverable and touch/click-toggleable contextual help. The ABC share help is attached to the inputs through accessible descriptions. It does not update form values or submit classification.

`WarehouseStructurePanel` separates create and edit state. A successful creation invalidates the appropriate queries and resets the form to creation mode; a location retains only its storage zone for convenient sequential entry. Updating retains the record and fresh version, while Cancel returns to creation. Failed writes do not activate edit mode or reset the draft. The location selection/version guard prevents submitting an unavailable selected record. Backend validation and optimistic concurrency remain authoritative.

## Product compatibility-group lookup

`ProductCatalogPage` loads group metadata through `productCatalogService.getCompatibilityGroups`, keyed by warehouse ID in TanStack Query. The controlled `CompatibilityGroupSearch` filters loaded code/name labels case-insensitively and uses a combobox/listbox with keyboard and mouse interaction. Changing the warehouse clears the group selection. Draft search text is not a valid selection; an unmatched draft or unavailable saved group must be explicitly resolved or cleared before save. Lookup failures expose a retry and disable saving until groups are loaded. Group names are rendered as text. Creating/updating a product still submits `compatibilityGroupId` or null; no compatibility rule, constraint or optimizer change is introduced.

Playwright binds a dedicated Vite instance on 4175 with strict port binding and disables reuse of existing instances; the normal development UI remains on 5173.
