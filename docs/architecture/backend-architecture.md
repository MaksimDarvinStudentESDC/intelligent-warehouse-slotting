# Backend architecture — placement and recommendations

Java 25 / Spring Boot / Spring Security / Spring Data JPA / PostgreSQL 17 / Flyway. Controllers expose DTOs; services coordinate business operations; repositories manage persistence. Flyway migrations V1–V4 are present.

```mermaid
flowchart TD
  UI[React SPA] --> API[REST controllers and Spring Security]
  API --> P[PlacementService]
  API --> H[StockMovementService]
  P --> C[HardConstraintsService]
  P --> R[JPA repositories]
  C --> R
  H --> R
  R --> DB[(PostgreSQL)]
```

`PlacementService.confirm` is transactional. Validate IDs, lock batch first and location second using pessimistic write locks, reject a non-awaiting batch or warehouse mismatch, compare the location version, then recheck hard constraints and reject expired batches. Update occupied volume and weight, set batch location/status/time, flush managed updates, insert and flush a putaway movement, and return a receipt. The location uses optimistic versioning in addition to the locks. The operator ID is derived from the authenticated account. The movement has a null source for initial putaway. Exceptions are mapped to HTTP errors by ApiExceptionHandler.

`StockMovementService.history` is read-only transactional; validates filters and warehouse existence, delegates to a repository specification, maps DTOs and sorts by performedAt and ID descending. The API uses zero-based pagination.

Transaction boundaries and locks are implemented; atomic rollback and concurrent capacity protection have not yet been established by real PostgreSQL integration tests. See [traceability](../requirements/placement-traceability.md).

## Recommendation architecture

```mermaid
flowchart TD
  API[Recommendation controller] --> RS[RecommendationService]
  Clock --> RS
  RS --> HC[HardConstraintsService]
  RS --> B1[NearestFeasibleStrategy]
  RS --> B2[PickFrequencyStrategy]
  RS --> WS[WeightedScoreStrategy]
  B2 --> CR[LatestProductClassificationRepository]
  WS --> CR
  WS --> CP[WeightedScoreConfigProvider]
  CP --> DB[(PostgreSQL strategy_configs)]
  WS --> CALC[WeightedScoreCalculator]
```

The read-only service selects a strategy by key, creates an EvaluationContext from the injected Clock, validates expiry and passes the shared feasible candidates to the strategy. The calculator is independent of persistence. See [recommendation engine](recommendation-engine.md).

## Stage 7 recommendation updates

RecommendationService resolves omitted topN from StrategyConfigRepository and delegates to the common bulk feasibility filter. CompatibilityConflictRepository retrieves conflicting location IDs in one query for grouped products; ungrouped products skip it. The shared evaluator is reused by individual checks and placement. Ranking strategies are registered through constructor injection. Read-only transactions do not freeze classification or configuration across experiments. Potential lazy zone loads and database/Java validation differences are deferred.
