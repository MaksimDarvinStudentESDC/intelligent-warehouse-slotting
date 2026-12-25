# Role-Based Access Control (RBAC)

## Scope and authority

This document records the implemented access policy for API v0.1.0, supporting BA US8.2. `SecurityConfig.java` is the authoritative backend policy; `frontend/src/context/permissions.ts` controls UI route access. The policy is deny by default. See [Security Architecture](security.md) and the [OpenAPI specification](api/openapi.yaml).

## Roles

| Database / API role | Spring Security authority | Intended responsibility |
|---|---|---|
| `operator` | `ROLE_OPERATOR` | Incoming batch registration, recommendations, confirmation and movement history |
| `planner` | `ROLE_PLANNER` | Product catalog creation, classification and planning |
| `manager` | `ROLE_MANAGER` | Warehouse monitoring, storage configuration and experiments |
| `business_manager` | `ROLE_BUSINESS_MANAGER` | Reads comparative experiments |
| `admin` | `ROLE_ADMIN` | Account administration |

Each account has one role. No role hierarchy or automatic administrator override is configured. The picker is a warehouse stakeholder, not a separate implemented account role.

## Implemented backend permission matrix

Allow means the security layer permits the request; business validation may still reject it. Deny means HTTP 403 for an authenticated active account. Unauthenticated requests to protected endpoints receive HTTP 401.

| Method and path | Operator | Planner | Manager | Business Manager | Admin |
|---|---|---|---|---|---|
| `POST /api/auth/login` | Public | Public | Public | Public | Public |
| `GET /api/auth/me` | Allow | Allow | Allow | Allow | Allow |
| `GET /api/admin/users` | Deny | Deny | Deny | Deny | Allow |
| `POST /api/admin/users` | Deny | Deny | Deny | Deny | Allow |
| `PUT /api/admin/users/{id}/role` | Deny | Deny | Deny | Deny | Allow |
| `POST /api/admin/users/{id}/deactivate` | Deny | Deny | Deny | Deny | Allow |
| `GET /api/products` | Allow | Allow | Deny | Deny | Deny |
| `POST /api/products` | Deny | Allow | Deny | Deny | Deny |
| `GET /api/products/catalog` | Deny | Allow | Deny | Deny | Deny |
| `GET /api/warehouses/{warehouseId}/compatibility-groups` | Deny | Allow | Deny | Deny | Deny |
| `PUT /api/products/{productId}` | Deny | Allow | Deny | Deny | Deny |
| `POST /api/products/{productId}/archive` | Deny | Allow | Deny | Deny | Deny |
| `POST /api/batches` | Allow | Deny | Deny | Deny | Deny |
| `PUT /api/batches/{batchId}` | Allow | Deny | Deny | Deny | Deny |
| `GET /api/warehouses/{warehouseId}/batches` | Allow | Allow | Allow | Deny | Deny |
| `GET /api/warehouses/{warehouseId}/locations` | Allow | Allow | Allow | Deny | Deny |
| `GET /api/constraints/batches/{batchId}/locations/{locationId}` | Allow | Deny | Deny | Deny | Deny |
| `GET /api/recommendations/batches/{batchId}` | Allow | Deny | Deny | Deny | Deny |
| `POST /api/classifications/run` | Deny | Allow | Deny | Deny | Deny |
| `POST /api/placements/confirm` | Allow | Deny | Deny | Deny | Deny |
| `GET /api/warehouses/{warehouseId}/movements` | Allow | Allow | Allow | Deny | Deny |
| `GET /api/warehouses/{warehouseId}/movements/filter-options` | Allow | Allow | Allow | Deny | Deny |
| `GET /api/warehouses/{warehouseId}/structure` | Deny | Deny | Allow | Deny | Deny |
| `POST /api/warehouses/{warehouseId}/structure/{zones or locations}` | Deny | Deny | Allow | Deny | Deny |
| `PUT /api/warehouses/{warehouseId}/structure/{zones or locations}/{id}` | Deny | Deny | Allow | Deny | Deny |
| `POST /api/imports/{type}` · `GET /api/imports/{type}/{id}` | Deny | Allow | Deny | Deny | Deny |
| `POST /api/experiments` | Deny | Allow | Allow | Deny | Deny |
| `GET /api/experiments` and its detail, results and comparison routes | Deny | Allow | Allow | Allow | Deny |
| `GET /api/warehouses/{warehouseId}/violations` | Deny | Deny | Allow | Deny | Deny |
| Unspecified API endpoints | Deny | Deny | Deny | Deny | Deny |

Swagger UI (`/swagger-ui.html`, `/swagger-ui/**`), `/v3/api-docs/**` and `/openapi.yaml` are public. Internal ERROR dispatches are permitted. Authentication uses the current active database account and role on each Bearer-authenticated request, regardless of the role embedded in the token.

## Implemented frontend route matrix

| Route | Operator | Planner | Manager | Business Manager | Admin | Status |
|---|---|---|---|---|---|---|
| `/` Home | Allow | Allow | Allow | Allow | Allow | Implemented |
| `/users` Users | Deny | Deny | Deny | Deny | Allow | Account creation, role assignment and deactivation |
| `/receive` Receive batch | Allow | Deny | Deny | Deny | Deny | Registration, recommendations and confirmation |
| `/locations` Locations | Allow | Allow | Allow | Deny | Deny | Occupancy for all three roles. Storage edits for Manager |
| `/violations` Constraint violations | Deny | Deny | Allow | Deny | Deny | Report filters and history |
| `/movements` Movement history | Allow | Allow | Allow | Deny | Deny | Implemented |
| `/import` Data import | Deny | Allow | Deny | Deny | Deny | CSV upload and progress |
| `/products` Catalog | Deny | Allow | Deny | Deny | Deny | Create, edit and archive products; search warehouse-specific compatibility groups |
| `/classification` ABC/XYZ | Deny | Allow | Deny | Deny | Deny | Classification and results |
| `/compare` Compare strategies | Deny | Allow | Allow | Allow | Deny | Experiment creation for Planner and Manager. Results for all three allowed roles |

Unauthenticated users must sign in. The UI filters navigation and guards direct route access; forbidden routes display Access denied. Backend authorization applies independently to each request.

The import type is one of `products`, `zones`, `locations`, `compat_groups`, `compat_conflicts`, `batches`, or `outbound_history`. Job status is scoped to the user who created the job.

## Not implemented

| Capability | Proposed role |
|---|---|
| Configure optimization rules | Manager |

## Verification and change procedure

The manual RBAC matrix covered five roles across nine protected/unknown endpoint cases (45 checks). Automated MockMvc tests reproduce these combinations and check unauthorized requests, inactive/missing accounts and login behavior. Allowed POST cases use malformed JSON and expect 400 to demonstrate passage through authorization without modifying data; they do not demonstrate successful business writes. The JWT role claim in the matrix tests intentionally differs from some database roles to verify that the database role is authoritative. Playwright covers login/logout, denied receiving access for Manager and Bearer/401 behavior with mocked API responses. The post-polish authorization matrix includes the read-only compatibility-group lookup: Planner is allowed, other roles are denied, and anonymous access is rejected. PostgreSQL coverage also exercises warehouse isolation and an unknown warehouse. See [post-polish verification](testing/evidence/ui-polish/README.md).

For every new endpoint, define permitted roles explicitly, add the method/path matcher before the deny-all rule, update both OpenAPI copies and this matrix, and add positive and negative authorization tests. Update frontend permissions only when a corresponding route is introduced or changed. Do not grant broad wildcard access merely to make tests pass.

Stage 8.5: desktop navigation was manually verified for all five roles; direct-route denial, login redirect and mobile navigation were confirmed by the operator of the development environment. Existing automated suites were reported passing.

Latest verification and scope: [NFR3](testing/evidence/nfr3/README.md), [release regression](testing/evidence/final-release/README.md). The business manager can view comparison results; the Locations route is not granted by the current permission matrix.
