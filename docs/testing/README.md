# Testing and verification

This index distinguishes current test instructions from historical results. Each evidence directory identifies its own snapshot and method; do not combine coverage counters or treat separate runs as the same Git commit.

## Run the checks

From `backend/` run `mvn -B -ntp clean verify` (Java 25; Docker/Testcontainers or a dedicated isolated PostgreSQL test database). From `frontend/` run `npm ci`, `npm run lint`, `npm run format:check`, `npm run build` and `npm run test`. CI enforces 80% backend line coverage and validates both OpenAPI copies. See [local setup](../development/local-setup.md).

## Backend verification snapshots

| Snapshot | Evidence |
| --- | --- |
| 16 December: 327 tests, 86.37% line coverage | [P0 backend](evidence/p0-backend/README.md) |
| 23 December: API error handling | [Error-handling evidence](evidence/api-error-handling/README.md) |
| 23 December: 403 tests, 92.02% line coverage | [Caching layer](evidence/caching-layer/README.md) |
| 23 December: 380 tests, 92.02% line coverage | [Suite consolidation](evidence/test-suite-consolidation/README.md) · [Scenario mapping](evidence/test-suite-consolidation/scenario-mapping.md) |
| 23 December: 382 tests, 91.94% line coverage | [Distributed tracing](evidence/distributed-tracing/README.md) |

The latest archived run recorded zero failures and skips using direct JUnit/JaCoCo with PostgreSQL; it is not itself a Maven or GitHub Actions run. Preserve original XML, CSV, hashes, log and metric evidence, even where counters are identical between snapshots.

## Functional, security and performance evidence

- [Historical API validation](evidence/api-validation-history.md): original observations and old error-response examples (not the current API contract).
- [Placement traceability and NFR7](../requirements/placement-traceability.md).
- [Stage 4 acceptance](stage4-acceptance.md) · [Recommendation requirements](../requirements/recommendation-traceability.md).
- [NFR3 input and secret-check coverage](nfr3-input-coverage.md).
- [Stage 7 performance results](recommendation-performance.md) · [Extended benchmark evidence](evidence/performance/extended/README.md).
- [Deployment/restart procedure](../../docker/README.md) · [Performance and NFR9 diagnostic procedure](../../docker/performance/README.md).
- [SI3 session protocol](evidence/SI3-session.md) · [Expert questions](evidence/SI3-questions.md). The supplied evidence does not establish completed human evaluation.
- [Research datasets and report](../experiment/experiment-results.md).

Keep original measurements and incomplete/failed results. A smoke check, a test count or an offline scan is not a substitute for final release validation.
