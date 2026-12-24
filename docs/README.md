# Project documentation

This index separates current software documentation from dated research and verification records.

## Getting started and deployment

- [Project overview and quick start](../README.md)
- [Local setup, launch modes and troubleshooting](development/local-setup.md)
- [Local demo data](../database/README.md) · [Defense environment](../database/DEFENSE-DEMO.md)
- [Containerization](deployment/containerization.md) · [CI/CD to EC2](deployment/github-actions-ec2.md)
- [Monitoring operations](../monitoring/README.md)

## API, architecture and database

- [API quick start](api/README.md) · [OpenAPI contract](api/openapi.yaml) · [Integration tutorial](api/integration-tutorial.md) · [Error handling](api/error-handling.md)
- [Backend architecture](architecture/backend-architecture.md) · [Frontend architecture](architecture/frontend-architecture.md) · [User flows](architecture/user-flows.md)
- [Recommendation engine](architecture/recommendation-engine.md) · [Caching](architecture/caching-layer.md) · [Distributed tracing](architecture/distributed-tracing.md)
- [Database architecture](database/database.md) · [Data dictionary](database/warehouse_slotting_data_dictionary.md) · [ER diagram (historical design)](database/ERDiagram.png)
- [Security](security.md) · [Role-based access control](rbac.md)

## Requirements and testing

- [Demand forecast](requirements/demand-forecast.md) · [Placement traceability](requirements/placement-traceability.md) · [Recommendation traceability](requirements/recommendation-traceability.md)
- [Testing index and dated evidence](testing/README.md)
- [Deployment validation](../docker/README.md) · [Performance benchmark](../docker/performance/README.md)

## Research

- [Main experimental report (Stage 5 and v1.3)](experiment/experiment-results.md)
- [Original experiment protocol](experiment/experiment-protocol.md) · [Frozen Stage 5 validation](experiment/stage5/README.md)
- [v1.3 protocol](PROTOCOL-v1.3.md) · [Execution clarification](PROTOCOL-v1.3-execution.md) · [Frozen checksum](protocol-v1.3.sha256)
- [Exploratory follow-up: limits, scale and criteria](experiment/exploratory-follow-up.md)
- [Result datasets and plots](results/) · [Experiment scripts](stage5/)
- [SI3 operator and expert materials](testing/evidence/SI3-session.md)

The original research report is retained in Russian without changing its statistical claims or equations. Its original references to `results/` and the v1.3 protocol files refer to the unchanged paths under `docs/`; execute commands from the working directories stated in that report. Dated research protocols, evidence and scripts remain versioned independently of living software documentation.

## Historical documents

- [Archive](archive/README.md)
