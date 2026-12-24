# Backend architecture — placement and recommendations

Java 25 / Spring Boot / Spring Security / Spring Data JPA / PostgreSQL 17 / Flyway. Controllers expose DTOs; services coordinate business operations; repositories manage persistence. Flyway migrations V1–V9 are present.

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

Two concurrent confirmations competed for a single location on PostgreSQL 17.5. One succeeded and one was rejected. See [placement evidence](../requirements/placement-traceability.md).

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
  CP --> CACHE[Spring Cache / Caffeine]
  CACHE -->|Miss or expiry| DB[(PostgreSQL strategy_configs)]
  WS --> CALC[WeightedScoreCalculator]
```

The read-only service selects a strategy by key, creates an EvaluationContext from the injected Clock, validates expiry and passes the shared feasible candidates to the strategy. The calculator is independent of persistence. See [recommendation engine](recommendation-engine.md).

## Candidate selection and ranking

RecommendationService resolves omitted topN from StrategyConfigRepository and delegates to the common bulk feasibility filter. The location repository prefilters physical candidates and CompatibilityConflictRepository retrieves conflicting location IDs in one query for grouped products; ungrouped products skip it. The shared evaluator is reused by individual checks and placement. Ranking strategies are registered through constructor injection. They use a bounded, stable TopNSelector rather than fully sorting every candidate; weighted score computes distance bounds over the complete feasible set. Read-only transactions do not freeze classification or configuration across experiments. Potential lazy zone loads and database/Java validation differences are deferred.


## Configuration caching

The active immutable weighted-score configuration is cached using Spring Cache and Caffeine (one entry, 60-second default TTL, synchronized loading). PostgreSQL remains the source of truth. Dynamic constraints, classifications, topN and ranking results are not cached. See [caching layer](caching-layer.md) for consistency, configuration and verification details.

## Distributed tracing

HTTP traces, selected service/repository spans and CSV worker context propagation integrate with the existing observability stack through OpenTelemetry OTLP and Tempo. See [distributed tracing](distributed-tracing.md) for boundaries, privacy controls, configuration and verification.
