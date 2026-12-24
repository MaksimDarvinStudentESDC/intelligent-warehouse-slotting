# API quick start

For developers and integrators. The [OpenAPI contract](openapi.yaml) is the authoritative reference for paths, schemas, parameters and response codes.

## Start the application

Follow the [local setup guide](../development/local-setup.md). Flyway applies migrations V1–V9 during backend startup; the Docker initialization script prepares database roles on a fresh volume. Use a dedicated demo database and [local demo loader](../../database/README.md) if test accounts and fixtures are needed.

| Launch mode | Base URL | Swagger UI |
| --- | --- | --- |
| Local backend / Compose development override | http://localhost:8080 | http://localhost:8080/swagger-ui.html |
| Isolated demo backend | http://localhost:8081 | http://localhost:8081/swagger-ui.html |
| Full Compose frontend proxy | http://localhost:5173 | Use the development override for direct Swagger access |

The API paths begin with `/api/`. The standalone OpenAPI resource is `/openapi.yaml` on the backend. The development override publishes host ports only on loopback. Use HTTPS for deployed access.

## Authentication and first request

An active account with the appropriate role is required. There is no public registration. An administrator can provision accounts through the account-management API. The local demo loader creates demo accounts with generated passwords. See [RBAC](../rbac.md) for permissions.

In Swagger UI, execute `POST /api/auth/login` with the account login and password. Copy the returned `accessToken`, click **Authorize**, and paste the token without the `Bearer` prefix. Use `GET /api/auth/me` to verify the account. Swagger logout removes its stored authorization, not the server-side validity of the token.

PowerShell example (use an operator, planner or manager account and adjust the backend port to your launch mode):

```powershell
$base = "http://localhost:8080"
$credential = Get-Credential -Message "Warehouse development account"
$body = @{login=$credential.UserName; password=$credential.GetNetworkCredential().Password} | ConvertTo-Json
$session = Invoke-RestMethod -Method Post -Uri "$base/api/auth/login" -ContentType "application/json" -Body $body
$headers = @{Authorization="Bearer $($session.accessToken)"}
Invoke-RestMethod -Uri "$base/api/auth/me" -Headers $headers
Invoke-RestMethod -Uri "$base/api/warehouses/1/locations" -Headers $headers
```

Replace warehouse ID `1` if necessary. Login returns `accessToken`, `tokenType`, `expiresIn` (seconds), and `user` (id, login, fullName, role). Do not publish the response token. Reauthenticate after expiry; there is no refresh endpoint.

A successful authenticated request returns HTTP 200. Never expose tokens or passwords in documentation.

## Main endpoint groups

| Group | Representative paths |
| --- | --- |
| Authentication | `POST /api/auth/login`, `GET /api/auth/me` |
| User administration | `/api/admin/users` |
| Product catalog | `/api/products`, `/api/products/catalog` |
| Warehouse structure | `/api/warehouses/{warehouseId}/structure`, `/api/warehouses/{warehouseId}/locations` |
| Batch registration and editing | `/api/batches`, `/api/warehouses/{warehouseId}/batches` |
| Constraints and recommendations | `/api/constraints/batches/{batchId}/locations/{locationId}`, `/api/recommendations/batches/{batchId}` |
| Placement and history | `/api/placements/confirm`, `/api/warehouses/{warehouseId}/movements` |
| ABC/XYZ classification | `/api/classifications/run` |
| CSV imports | `/api/imports/{type}`, `/api/imports/{type}/{id}` |
| Experiments and comparison | `/api/experiments`, `/api/experiments/{id}/comparison` |

This is a navigation list, not a second API contract. Consult the OpenAPI specification for methods, schemas and all supported paths.

## Recommendations and placement

Specify `strategy` as `nearest_feasible`, `pick_frequency` or `weighted_score`. The API default is B1; the receiving UI explicitly selects Weighted Score. `topN` accepts 1–100 and, when omitted, uses the active database configuration (initially 5). All ranked items expose free and projected remaining volume and weight. Ranking does not reserve capacity. Confirm with the selected `locationVersion`; an alternative location requires a reason. See [recommendation engine](../architecture/recommendation-engine.md) and the [integration tutorial](integration-tutorial.md).

## Errors, compatibility and security

The current API uses the shared error envelope described in [error handling](error-handling.md). Authentication failures return 401; authorization failures return 403. Reauthenticate after token expiry; there is no refresh or logout revocation endpoint. Movement history uses zero-based pagination. The contract is currently unversioned at the URL level; no new API version or rate-limiting behavior is introduced by this document.

## Further references

- [API integration tutorial](integration-tutorial.md)
- [Historical manual validation](../testing/evidence/api-validation-history.md) — dated observations, not current contract fixtures
- [Security architecture](../security.md) · [Role matrix](../rbac.md)
- [Troubleshooting](../development/local-setup.md#troubleshooting-and-checks)

Keep `docs/api/openapi.yaml` and `backend/src/main/resources/static/openapi.yaml` byte-identical; CI checks both.
