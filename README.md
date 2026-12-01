# intelligent-warehouse-slotting

# Intelligent Warehouse Slotting

## Project Overview

An educational diploma project focused on developing a web-based system for intelligent warehouse storage location optimization.

The system aims to recommend suitable storage locations for incoming products or batches based on several criteria:

- Product movement frequency and demand dynamics.
- ABC/XYZ product classification.
- Product dimensions and weight.
- Available storage capacity.
- Distance to picking and shipping areas.
- Product compatibility constraints.
- Remaining shelf life and expiry dates.

The system uses a combination of hard constraints and multi-criteria ranking to evaluate suitable storage locations and generate explainable placement recommendations.

## Technology Stack

| Component           | Technology        |
|---------------------|-------------------|
| Backend             | Java, Spring Boot |
| Frontend            | React             |
| Database            | PostgreSQL        |
| Database migrations | Flyway            |
| Version control     | Git, GitHub       |

## Main Features

Implemented functionality:

- JWT authentication and role-based authorization.
- Product creation, batch registration and warehouse location listing.
- ABC/XYZ classification and hard-constraint validation.
- Three recommendation strategies: nearest feasible, pick frequency and weighted score.
- Database-backed scoring weights, shelf-life-aware ranking and score breakdowns.
- Frontend strategy selection (weighted default), ranked cards, capacity snapshots and projected remaining capacity.
- Transactional placement confirmation and movement history.

Remaining work includes complete warehouse/catalog management, reproducible simulation, KPI comparison and full experimental validation.

## Project Structure

- `backend/` — Spring Boot application.
- `frontend/` — React application.
- `database/` — SQL migrations, seed data, views and database scripts.
- `docs/` — technical documentation and architecture diagrams.

## Project Status

The backend recommendation engine and placement workflow are implemented. The receiving frontend integrates all three strategies, explanations, capacity and confirmation. Local sequential performance testing passed at 1,000 locations after bulk compatibility optimization. Full experimental validation, concurrent PostgreSQL tests and remaining catalog/analytics workflows are pending.

## Getting Started and Documentation

- [Setup and API guide](docs/api/README.md)
- [OpenAPI contract](docs/api/openapi.yaml)
- [Recommendation engine](docs/architecture/recommendation-engine.md)
- [E4/E5 requirements traceability](docs/requirements/recommendation-traceability.md)
- [Backend architecture](docs/architecture/backend-architecture.md)
- [Database](docs/database/database.md)
- [Performance results and limitations](docs/testing/recommendation-performance.md)
- [Validation evidence](docs/api/validation-results.md)

Run `mvn clean verify` from `backend/` to execute the backend checks and JaCoCo gate.

## Security

Application credentials and sensitive configuration must be provided through environment variables.

No passwords, API keys or other secrets should be committed to this repository.

## Disclaimer

This is an educational project developed as part of a bachelor's degree diploma.