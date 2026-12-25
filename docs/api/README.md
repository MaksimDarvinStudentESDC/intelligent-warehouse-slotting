# Intelligent Warehouse Slotting Optimization System — Getting Started

## 1. Overview

The Intelligent Warehouse Slotting Optimization System is a web-based application developed as part of a bachelor's degree project. The system provides storage location recommendations for incoming product batches based on warehouse capacity, product characteristics, compatibility constraints, demand classification, shelf life, and distances to operational zones.

This guide explains how to configure the development environment, initialize the database, start the backend, access the API documentation, and execute the first API request.

## 2. Prerequisites

| Software | Version |
|---|---|
| Java Development Kit | 25 |
| Maven | 3.9+ recommended |
| PostgreSQL | 17 |
| Docker and Docker Compose | Docker Compose V2 |
| Git | 2.x |
| Node.js and npm | Required for frontend development |

Verify the installed tools:

```bash
java -version
mvn -version
docker --version
docker compose version
git --version
```

Ensure Maven uses Java 25.

## 3. Project Structure

```text
intelligent-warehouse-slotting/
├── backend/
│   ├── src/main/java/
│   ├── src/main/resources/
│   │   ├── db/migration/
│   │   ├── static/openapi.yaml
│   │   ├── demo_warehouse.sql
│   │   └── application.properties
│   └── pom.xml
├── database/
├── docs/
│   ├── api/
│   ├── architecture/
│   └── database/
├── frontend/
├── .env.example
└── docker-compose.yml
```

The backend uses Java and Spring Boot, PostgreSQL for persistent storage, and Flyway for database migrations.

## 4–8. Configure, start and seed the application

Follow the [root launch guide](../../README.md#choose-a-launch-mode) and [database guide](../../database/README.md). They are the canonical instructions for credentials, PostgreSQL, Flyway V1–V9, and demo accounts. Use a fresh .env only for a fresh environment; do not overwrite existing credentials. Generate a Base64 signing key with at least 32 decoded random bytes and never commit it.

| Mode | Direct API | PostgreSQL from host | Frontend |
| --- | --- | --- | --- |
| Full Compose | Internal; proxy via frontend | Internal | http://127.0.0.1:5173 |
| Compose dev override / normal local development | http://localhost:8080 | 5433 | 5173 |
| Isolated local demo | http://localhost:8081 | 5434 | 5173 |
| Isolated defense demo | http://localhost:8082 | 5435 | 5174 |

Use the [defense guide](../../database/DEFENSE-DEMO.md) for that last mode. The normal demo loader creates active development accounts and seeds fixtures; do not manually recreate roles or use placeholder passwords. The initialization script creates database roles on an empty volume, Flyway migrates the schema and Hibernate validates it.

## 9. Access API Documentation

The REST API is documented using OpenAPI 3.0.3.

| Resource | Address |
|---|---|
| API base URL | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI specification | http://localhost:8080/openapi.yaml |

Swagger UI allows developers to inspect endpoints, request parameters and response models, and execute requests. The repository specification is [openapi.yaml](./openapi.yaml). It has 32 paths and 35 documented operations; the classpath copy must remain byte-identical. The contract version is 0.1.0; the implemented URL prefix is /api, not /api/v1. Use the direct API port matching the selected launch mode.

## 10. Execute Your First API Request

An existing active account with a BCrypt password hash is required. There is no public registration. An Admin can provision accounts through the account-management API. The standard demo loader provisions development accounts; the legacy demo_warehouse.sql fixture alone does not. Use an account with the appropriate role; never store plaintext passwords in the database.

In Swagger UI, execute `POST /api/auth/login` with the account login and password. Copy the returned `accessToken`, click **Authorize**, and paste the token without the `Bearer` prefix. Use `GET /api/auth/me` to verify the account. Swagger logout removes its stored authorization, not the server-side validity of the token.

PowerShell example (use an operator, planner or manager account):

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

Expected status: `200 OK`.

Example response:

```json
[
  {
    "id": 1,
    "code": "ST-01",
    "zoneId": 4,
    "capacityDm3": 100,
    "occupiedDm3": 0,
    "maxWeightKg": 60,
    "distanceToReceivingM": 10,
    "distanceToPickingM": 5,
    "distanceToShippingM": 9,
    "active": true
  }
]
```

Actual identifiers and values depend on database contents. A successful response confirms that the backend can retrieve location data from PostgreSQL.

## 11. Available API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/auth/login` | Authenticate an existing account |
| GET | `/api/auth/me` | Retrieve the current authenticated user |
| GET | `/api/admin/users` | List accounts without password fields |
| POST | `/api/admin/users` | Create an account with `login`, `fullName`, `password` and `role` |
| PUT | `/api/admin/users/{id}/role` | Assign a role using `{"role":"planner"}` |
| POST | `/api/admin/users/{id}/deactivate` | Deactivate an account |
| POST | `/api/products` | Create a product |
| GET | `/api/products/catalog` | List editable product details for the planner |
| GET | `/api/warehouses/{warehouseId}/compatibility-groups` | List warehouse compatibility groups (planner) |
| PUT | `/api/products/{productId}` | Replace editable fields of an active product |
| POST | `/api/products/{productId}/archive` | Archive a product |
| POST | `/api/batches` | Register an incoming batch |
| GET | `/api/warehouses/{warehouseId}/batches` | Retrieve warehouse batches |
| GET | `/api/warehouses/{warehouseId}/locations` | Retrieve active storage locations |
| GET | `/api/constraints/batches/{batchId}/locations/{locationId}` | Evaluate storage constraints |
| GET | `/api/recommendations/batches/{batchId}` | Generate ranked recommendations |
| POST | `/api/classifications/run` | Execute ABC/XYZ classification |
| POST | `/api/placements/confirm` | Confirm a putaway (operator) |
| GET | `/api/warehouses/{warehouseId}/movements` | Filter and page movement history (operator, planner, manager) |
| GET | `/api/products` | List active products in live warehouses |
| PUT | `/api/batches/{batchId}` | Update a pending batch |
| GET | `/api/warehouses/{warehouseId}/movements/filter-options` | List movement filter options |
| GET | `/api/experiments` | List experiments |
| POST | `/api/experiments` | Create and queue an experiment |
| GET | `/api/experiments/{id}` | Get experiment and run statuses |
| GET | `/api/experiments/{id}/results` | Get strategy metrics |
| GET | `/api/experiments/{id}/comparison` | Compare validation results |
| GET | `/api/warehouses/{warehouseId}/structure` | List storage zones and locations |
| POST | `/api/warehouses/{warehouseId}/structure/zones` | Create storage zone |
| PUT | `/api/warehouses/{warehouseId}/structure/zones/{id}` | Update storage zone |
| POST | `/api/warehouses/{warehouseId}/structure/locations` | Create storage location |
| PUT | `/api/warehouses/{warehouseId}/structure/locations/{id}` | Update storage location |
| POST | `/api/imports/{type}` | Submit a CSV import |
| GET | `/api/imports/{type}/{id}` | Read import progress and row errors |
| GET | `/api/warehouses/{warehouseId}/violations` | List recorded hard-constraint rejections |

Login is public. All other listed operations require a Bearer token. Product creation, editing, archiving, compatibility-group lookup and classification require Planner; batch creation, constraint checks and recommendations require Operator. Warehouse batch/location lists allow Operator, Planner and Manager. All five roles can access `/api/auth/me`. Unspecified endpoints are denied (except explicitly public documentation resources).

Account administration requires the Admin role. Create accounts with a password of at least eight characters
and at most 72 UTF-8 bytes. Responses contain account details and active status without password fields.
Duplicate logins (case-insensitive) and attempts to remove your own Admin role or deactivate your own
account return `409`. Role changes and deactivation take effect on the next authenticated request.

Product forms retrieve compatibility groups for the selected warehouse using the read-only Planner
endpoint `GET /api/warehouses/{warehouseId}/compatibility-groups`. The response contains each
group's `id`, `code` and `name`; an empty warehouse group list returns `[]`, and an unknown
warehouse returns `404`. The UI searches by code or name and submits the selected ID (or
`null` when cleared). The product write contract and compatibility rules are unchanged.

Product updates accept `sku`, `name`, `lengthMm`, `widthMm`, `heightMm`, `unitWeightKg` and
`outboundFlow`. Omit or send `null` for `compatibilityGroupId` and `shelfLifeDays` to clear them.
The product remains in its warehouse and its unit volume is recalculated from the dimensions.
A duplicate SKU in the warehouse or an attempt to edit an archived product returns `409`.

Archiving requires no request body and can be repeated. Both operations return `200` with
product details, including `archived`, or `404` if the product does not exist. Archived products
are excluded from the active picker and cannot receive new batches. Existing batches retain
their stored volume and weight. Placement rules that read product metadata use current values.

Placement confirmation requires the selected recommendation’s `locationVersion`. See the [integration tutorial](integration-tutorial.md) for confirmation and history examples.

For complete request and response models, consult the OpenAPI specification.

## 12. Start the Frontend (Optional)

Open a separate terminal from the project root:

```bash
cd frontend
npm ci
npm run dev
```

Open the URL displayed by Vite, normally `http://localhost:5173`. Keep the backend running to use real API data. Sign in with an active account. The tab-scoped session is restored after reload via /api/auth/me until expiry or logout. Configure the matching VITE_API_PROXY_TARGET before launching Vite if using port 8081 or 8082.

## 13. Troubleshooting

| Problem | Possible solution |
|---|---|
| PostgreSQL connection refused | Verify the selected database is running and the matching host port (5433, 5434 or 5435) is available. |
| Password authentication failed | Verify credentials and environment variables. |
| Role warehouse_owner does not exist | Complete role initialization before starting Flyway. |
| Permission denied for table | Verify runtime database permissions. |
| Unsupported Java version | Verify JAVA_HOME and the Java version used by Maven. |
| Backend fails during JWT initialization | Check that JWT_SECRET is valid Base64 with at least 32 decoded bytes and expiration is positive. |
| HTTP 401 | Check credentials, account activity or token expiry; sign in again. |
| HTTP 403 | Use an account with the required role. |
| Swagger UI unavailable | Verify the backend is running on the selected direct API port (8080, 8081 or 8082). |
| Warehouse not found | Initialize demo data and verify the warehouse ID. |
| Empty location list | Verify the warehouse contains active locations. |
| Frontend API connection error | Verify the backend is running on the selected direct API port (8080, 8081 or 8082). |

## 14. Further Documentation

- [API Integration Tutorial](./integration-tutorial.md)
- [OpenAPI Specification](./openapi.yaml)
- [Error Handling](./error-handling.md)
- [API Validation Results](./validation-results.md)

## 15. Security and Project Scope

Database credentials must be provided through environment variables and must not be committed to the repository. This setup is intended for local development and educational evaluation. Database roles provide separation of database privileges; they do not replace HTTP authentication or application-level authorization.

Application authentication uses BCrypt and HS256 JWTs. Authorization checks the current active database account and role. Use HTTPS outside local development. Client logout does not revoke an already issued token; no refresh or revocation endpoint is implemented. Disable temporary Spring Security DEBUG logging before non-local deployment.

## 16. Recommendation Engine

The operator endpoint `GET /api/recommendations/batches/{batchId}` accepts `strategy` (`nearest_feasible`, `pick_frequency`, `weighted_score`) and `topN` (1–100; omitted value comes from the active database configuration, initially 5). The default strategy is nearest feasible. All strategies share feasibility filtering and expiry validation. See [algorithm and configuration reference](../architecture/recommendation-engine.md).

### Capacity and receiving UI (Stage 5)

All three strategies return `freeVolumeDm3`, `freeWeightKg`, `remainingVolumeDm3`, and `remainingWeightKg` per ranked item. For a batch of 60 dm³ and 30 kg, a location with 120 dm³ and 75 kg free has projected remaining capacity of 60 dm³ and 45 kg. Ranking does not reserve capacity. Confirm using `locationVersion`; refresh after a recoverable conflict. The UI explicitly requests `weighted_score` by default, but API callers omitting strategy still receive B1. Historical examples above may omit fields added later.

## Release validation

The configured Redocly CI job succeeded on the [tested release](../testing/evidence/final-release/README.md). Static contract validation does not replace a runtime Swagger smoke test. See [validation history](validation-results.md).
