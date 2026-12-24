# Recommendation Engine — technical reference

## Shared pipeline

`RecommendationService` validates topN (1–100), strategy key, batch existence and expiry, queries physically feasible warehouse candidates (active, capacity and dimensional prefilter) and calls `HardConstraintsService`. Constraints include awaiting-putaway status, storage zone, warehouse, available volume and weight, item dimensions (horizontal rotation allowed) and compatibility. All strategies receive the same candidate set. `feasibleCount` is its size before truncation. No feasible candidates yields an empty list. Recommendations do not mutate inventory.

## Strategies

| Key | Ranking | Tie-break |
|---|---|---|
| nearest_feasible (B1, API default) | Receiving distance ascending | Location ID |
| pick_frequency (B2) | Latest ABC target tier first, then outbound distance ascending | Location ID |
| weighted_score | Total descending | Outbound distance ascending, then location ID |

B2 maps A to FAST, B to MIDDLE, C to REMAINING. Nonmatching tiers remain eligible as fallback. Missing ABC removes tier preference. B2 and weighted use shipping distance/tier for SHIPPING products and picking otherwise. B1/B2 return null scoreBreakdown.

## Weighted scoring

All components are normalized to [0,1]. Let clamp(x) = max(0,min(1,x)).

- Distance D = (maxDistance - distance)/(maxDistance - minDistance), or 1 if all distances are equal. Bounds use all feasible candidates before topN.
- Classification C: let v = 0 for X or missing XYZ, 0.05 for Y, 0.10 for Z. A: clamp(D - v D (1-D)); B: clamp(1 - abs(D - (0.6+v))); C: clamp(1 - 0.8 abs(D - (0.2+v))). Missing ABC yields 0.5 and classificationMissing=true. Invalid classes fail. The C curve reduces distance sensitivity; coefficients are heuristic, not empirically calibrated.
- Expiry E: let r be days from evaluation date to expiry and H the configured positive horizon. Q = clamp(1-r/H). Tier score T is 1 for FAST, 0.5 for MIDDLE, 0 for REMAINING. Accessibility A = 0.5 D + 0.5 T. E = (1-Q)*0.5 + Q*A. Missing expiry yields 0.5 and expiryUnknown=true. At or beyond H, E=0.5; expiry today has Q=1. Expired batches are rejected. Tier is required only when urgency is positive.
- Volume fit U = batchVolume / (capacity - occupiedVolume), clamped. Positive volumes and feasible fit are required. This is a local packing heuristic, not the warehouse utilization KPI.

Total S = w_distance D + w_class C + w_shelf_life E + w_density U. The response exposes all components, weighted contributions, total and missing-data flags. Floating-point rounding is expected. Invalid scoring inputs fail rather than being silently dropped.

## Configuration

`WeightedScoreConfigProvider` loads the validated default weighted_score profile through Spring Cache/Caffeine. A cold load or write-based TTL expiration reads `StrategyConfigRepository`; a cache hit reuses the immutable configuration. Default TTL is 60 seconds. See [caching layer](caching-layer.md). V4 seeded the original weights. V9 activates W1 (distance 0.50, classification 0.20, expiry 0.15, utilization 0.15) with a 30-day horizon. Java requires finite weights in [0,1], sum within 1e-9 of 1, positive horizon. Missing configuration fails. The API does not expose a configuration editing endpoint or select a frozen experiment configuration. If topN is omitted, RecommendationService reads top_n from the single active default configuration, for all strategies. Explicit topN overrides it. The initial value is 5; allowed range is 1–100. Missing or invalid default configuration fails. The frontend omits topN.

## Evaluation context and expiry policy

`EvaluationContext` carries a non-null LocalDate. Live requests use LocalDate.now(injected Clock); the configured clock uses the system default zone. Internal callers can supply an explicit context; there is no public evaluation-date parameter. `BatchExpiryPolicy` treats expiry strictly before evaluation date as expired. All recommendations return HTTP 400 with `Expired batch cannot be ranked` for expired batches. Placement rechecks expiry using its injected clock after other placement validations and returns 409 `BATCH_EXPIRED` if expired. Expiry today is not expired under this policy. The standalone hard-constraint check does not implement expiry validation.

## Reproducibility and limitations

Explicit dates and deterministic tie-breaks support repeatable ranking for unchanged inputs. Classification is still the latest persisted run and configuration is live; neither is frozen by EvaluationContext. Full reproducibility requires fixed initial state, classification/configuration snapshots, arrival sequence and seed. The heuristic is not proof of KPI improvement. The experiment engine is implemented and its protocol and limitations are documented in the [research report](../experiment/experiment-results.md). Formal human SI3 validation remains unmeasured in the supplied evidence. Local performance evidence is available in [performance results](../testing/recommendation-performance.md). Frontend score presentation is implemented. PostgreSQL competing-placement verification passed; see [NFR7 evidence](../requirements/placement-traceability.md). Do not infer forced mid-transaction rollback coverage from that test alone. Missing or inconsistent scoring data may result in a sanitized server error; see the [shared error contract](../api/error-handling.md).

## Verification

Run `mvn clean verify` in backend. Relevant tests: WeightedScoreCalculatorTest, WeightedScoreScenarioTest, WeightedScoreStrategyTest, StrategyComparisonTest, RecommendationServiceTest, NearestFeasibleStrategyTest, PickFrequencyStrategyTest and PlacementServiceTest. See [historical manual evidence](../testing/evidence/api-validation-history.md), [performance evidence](../testing/recommendation-performance.md) and [test suite evidence](../testing/README.md). TopNSelectorTest, TopNStrategyParityTest and RecommendationCandidatePostgresTest cover selection parity and candidate prefiltering. Keep both OpenAPI copies byte-identical.

## Capacity snapshot and frontend

RecommendationService enriches ranked items for all strategies with freeVolumeDm3, freeWeightKg, remainingVolumeDm3 and remainingWeightKg. Free capacity equals the location limit minus current occupancy; remaining capacity subtracts the incoming batch volume or weight. These values are read-only projections, not reservations. Confirmation uses locationVersion and revalidates constraints. The frontend explicitly requests weighted_score by default, while the REST default remains nearest_feasible.

## Bulk compatibility

The shared filter retrieves conflicting location IDs once per request when the incoming product has a compatibility group, and skips that query otherwise. Membership checks reuse the same constraint evaluation logic as individual validation. Placement still revalidates individually after locking. This removes per-candidate compatibility queries, not all possible ORM queries. The repository applies a physical prefilter; the in-memory evaluator still checks feasibility. All ranking strategies use `TopNSelector`, a bounded priority queue with stable tie handling. For n inspected candidates, f feasible candidates and k = min(topN, f), selection takes O(f log(k + 1)) comparisons plus O(k log(k + 1)) ordering of the retained winners (absorbed by the selection bound). Filtering and ranking in memory therefore cost O(n + f log(k + 1)), excluding SQL, ORM and other external work; the selector retains O(k) auxiliary entries, not the entire service. Weighted Score computes normalization bounds over all feasible candidates and scores each candidate once before truncation. This does not establish an end-to-end asymptotic latency guarantee.

## Deferred technical debt

Database and Java Top N and weight-sum validation differ; current valid settings are unaffected. Missing XYZ uses the X adjustment; coefficients are heuristic. Class C can still favor closer locations under default weights. Scores are relative to the feasible set, and exact floating-point comparisons govern ties. Configuration/classification snapshots and isolated simulation state remain necessary for experiments.
