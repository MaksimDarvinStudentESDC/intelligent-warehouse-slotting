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

## 4. Environment Configuration

From the project root, create a local `.env` file.

Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Linux or macOS:

```bash
cp .env.example .env
```

Configure the following variables:

```dotenv
POSTGRES_DB=warehouse_slotting
POSTGRES_ADMIN_USER=postgres
POSTGRES_ADMIN_PASSWORD=change_me_admin
DB_URL=jdbc:postgresql://localhost:5433/warehouse_slotting
DB_APP_USERNAME=warehouse_app
DB_APP_PASSWORD=change_me_app
DB_MIGRATOR_USERNAME=warehouse_migrator
DB_MIGRATOR_PASSWORD=change_me_migrator
JWT_SECRET=
JWT_EXPIRATION_SECONDS=1800
```

`JWT_SECRET` is required: use a Base64-encoded random key of at least 32 decoded bytes. `JWT_EXPIRATION_SECONDS` defaults to 1800 and must be positive. Generate a local key in PowerShell:

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:JWT_EXPIRATION_SECONDS = "1800"
```

For Bash, generate a key with `openssl rand -base64 32` and store it privately in `.env`. For IntelliJ, configure the same variables in the backend Run Configuration. Keep the key stable across restarts if existing tokens must remain valid. Never commit or publish the key.

Replace example passwords with local development credentials. Do not commit `.env` to version control.

## 5. Start PostgreSQL

```bash
docker compose up -d
docker compose ps
```

| Parameter | Value |
|---|---|
| Host | localhost |
| Port | 5433 |
| Database | warehouse_slotting |
| Container | warehouse-slotting-db |

Wait until PostgreSQL is ready.

## 6. Initialize Database Roles

| Role | Responsibility |
|---|---|
| warehouse_owner | Database object ownership |
| warehouse_migrator | Flyway schema migrations |
| warehouse_app | Application runtime access |

For a new local database, connect as the PostgreSQL administrator:

```bash
docker exec -it warehouse-slotting-db psql -U postgres -d warehouse_slotting
```

Create the required roles if they do not already exist:

```sql
CREATE ROLE warehouse_owner NOLOGIN;
CREATE ROLE warehouse_migrator LOGIN PASSWORD 'change_me_migrator';
CREATE ROLE warehouse_app LOGIN PASSWORD 'change_me_app';
GRANT warehouse_owner TO warehouse_migrator;
GRANT CONNECT ON DATABASE warehouse_slotting TO warehouse_migrator, warehouse_app;
GRANT USAGE, CREATE ON SCHEMA public TO warehouse_owner, warehouse_migrator;
GRANT USAGE ON SCHEMA public TO warehouse_app;
ALTER DEFAULT PRIVILEGES FOR ROLE warehouse_owner IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO warehouse_app;
ALTER DEFAULT PRIVILEGES FOR ROLE warehouse_owner IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO warehouse_app;
```

Use passwords matching the local environment. Do not recreate existing roles. Exit with `\q`.

## 7. Start the Backend

Windows PowerShell (in the same terminal where JWT variables were set in Section 4):

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5433/warehouse_slotting"
$env:DB_APP_USERNAME = "warehouse_app"
$env:DB_APP_PASSWORD = "change_me_app"
$env:DB_MIGRATOR_USERNAME = "warehouse_migrator"
$env:DB_MIGRATOR_PASSWORD = "change_me_migrator"
cd backend
mvn spring-boot:run
```

Linux or macOS:

```bash
set -a
source .env
set +a
cd backend
mvn spring-boot:run
```

Docker Compose reads `.env` automatically, but a separately launched Spring Boot process requires its own environment configuration. During startup Flyway executes V1 (schema creation), V2 (constraints and supporting logic), and V3 (reference data initialization). Hibernate validates the schema.

Backend URL: `http://localhost:8080`.

## 8. Initialize Demo Warehouse Data

The development-only script `backend/src/main/resources/demo_warehouse.sql` creates a demonstration warehouse, four operational zones and twelve storage locations (ST-01 through ST-12). Run it after successful Flyway migration, from the project root:

```bash
docker cp backend/src/main/resources/demo_warehouse.sql warehouse-slotting-db:/tmp/demo_warehouse.sql
docker exec -it warehouse-slotting-db psql -U postgres -d warehouse_slotting -v ON_ERROR_STOP=1 -f /tmp/demo_warehouse.sql
docker exec -it warehouse-slotting-db psql -U postgres -d warehouse_slotting -c "SELECT id, name FROM warehouses;"
```

Use the actual warehouse ID returned by the database in subsequent requests.

## 9. Access API Documentation

The REST API is documented using OpenAPI 3.0.3.

| Resource | Address |
|---|---|
| API base URL | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI specification | http://localhost:8080/openapi.yaml |

Swagger UI allows developers to inspect endpoints, request parameters and response models, and execute requests. The repository specification is [openapi.yaml](./openapi.yaml).

## 10. Execute Your First API Request

An existing active account with a BCrypt password hash is required. There is no public registration. An Admin can provision accounts through the account-management API. Demo warehouse initialization does not provision accounts. Ask the local database administrator to provision a development account with an appropriate role; never store plaintext passwords in the database.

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

Login is public. All other listed operations require a Bearer token. Product creation, editing, archiving and classification require planner; batch creation, constraint checks and recommendations require operator; warehouse lists allow operator, planner and manager. All five roles can access `/api/auth/me`. Unspecified endpoints are denied (except explicitly public documentation resources).

Account administration requires the Admin role. Create accounts with a password of at least eight characters
and at most 72 UTF-8 bytes. Responses contain account details and active status without password fields.
Duplicate logins (case-insensitive) and attempts to remove your own Admin role or deactivate your own
account return `409`. Role changes and deactivation take effect on the next authenticated request.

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

Open the URL displayed by Vite, normally `http://localhost:5173`. Keep the backend running to use real API data. Sign in with an active account. The frontend stores the token in memory; refreshing the page requires login again.

## 13. Troubleshooting

| Problem | Possible solution |
|---|---|
| PostgreSQL connection refused | Verify the container is running and port 5433 is available. |
| Password authentication failed | Verify credentials and environment variables. |
| Role warehouse_owner does not exist | Complete role initialization before starting Flyway. |
| Permission denied for table | Verify runtime database permissions. |
| Unsupported Java version | Verify JAVA_HOME and the Java version used by Maven. |
| Backend fails during JWT initialization | Check that JWT_SECRET is valid Base64 with at least 32 decoded bytes and expiration is positive. |
| HTTP 401 | Check credentials, account activity or token expiry; sign in again. |
| HTTP 403 | Use an account with the required role. |
| Swagger UI unavailable | Verify the backend is running on port 8080. |
| Warehouse not found | Initialize demo data and verify the warehouse ID. |
| Empty location list | Verify the warehouse contains active locations. |
| Frontend API connection error | Verify the backend is running on port 8080. |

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
