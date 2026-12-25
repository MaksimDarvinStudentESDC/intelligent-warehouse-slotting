# Recommendation Engine — technical reference

## Shared pipeline

`RecommendationService` validates topN (1–100), strategy key, batch existence and expiry, retrieves active warehouse locations and calls `HardConstraintsService`. Constraints include awaiting-putaway status, storage zone, warehouse, available volume and weight, item dimensions (horizontal rotation allowed) and compatibility. All strategies receive the same candidate set. `feasibleCount` is its size before truncation. No feasible candidates yields an empty list. Recommendations do not mutate inventory.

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

`WeightedScoreConfigProvider` obtains the default weighted_score configuration via the repository with the [configuration cache](caching-layer.md); a cache hit avoids a database read. V4 seeded the original weights. V9 activates W1 (distance 0.50, classification 0.20, expiry 0.15, utilization 0.15) with a 30-day horizon. Java requires finite weights in [0,1], sum within 1e-9 of 1, positive horizon. Missing configuration fails. The API does not expose a configuration editing endpoint or select a frozen experiment configuration. If topN is omitted, RecommendationService reads top_n from the single active default configuration, for all strategies. Explicit topN overrides it. The initial value is 5; allowed range is 1–100. Missing or invalid default configuration fails. The frontend omits topN.

## Evaluation context and expiry policy

`EvaluationContext` carries a non-null LocalDate. Live requests use LocalDate.now(injected Clock); the configured clock uses the system default zone. Internal callers can supply an explicit context; there is no public evaluation-date parameter. `BatchExpiryPolicy` treats expiry strictly before evaluation date as expired. All recommendations return HTTP 400 with `Expired batch cannot be ranked` for expired batches. Placement rechecks expiry using its injected clock after other placement validations and returns 409 `BATCH_EXPIRED` if expired. Expiry today is not expired under this policy. The standalone hard-constraint check does not implement expiry validation.

## Reproducibility and limitations

Explicit dates and deterministic tie-breaks support repeatable ranking for unchanged inputs. Classification is still the latest persisted run and configuration is live; neither is frozen by EvaluationContext. Full reproducibility requires fixed initial state, classification/configuration snapshots, arrival sequence and seed. The heuristic is not proof of KPI improvement. The experiment engine and frozen Stage 5 comparison are implemented; [results](../README.md) remain Partially achieved. A limited [SI3 assessment](../testing/evidence/SI3-session.md) found 2/2 participants met the threshold, with 9/10 unassisted answers. Local performance evidence is available in [performance results](../testing/recommendation-performance.md). Frontend score presentation is implemented. The real PostgreSQL concurrency test passed; a separate forced mid-transaction rollback remains unverified. Invalid or inconsistent scoring data can result in server errors; see the [sanitized error envelope](../api/error-handling.md).

## Verification

Run `mvn clean verify` in backend. Relevant tests: WeightedScoreCalculatorTest, WeightedScoreScenarioTest, WeightedScoreStrategyTest, StrategyComparisonTest, RecommendationServiceTest, NearestFeasibleStrategyTest, PickFrequencyStrategyTest and PlacementServiceTest. See [manual evidence](../api/validation-results.md). Keep both OpenAPI copies byte-identical.

## Capacity snapshot and frontend

RecommendationService enriches ranked items for all strategies with freeVolumeDm3, freeWeightKg, remainingVolumeDm3 and remainingWeightKg. Free capacity equals the location limit minus current occupancy; remaining capacity subtracts the incoming batch volume or weight. These values are read-only projections, not reservations. Confirmation uses locationVersion and revalidates constraints. The frontend explicitly requests weighted_score by default, while the REST default remains nearest_feasible.

## Bulk compatibility

The shared filter retrieves conflicting location IDs once per request when the incoming product has a compatibility group, and skips that query otherwise. Membership checks reuse the same constraint evaluation logic as individual validation. Placement still revalidates individually after locking. This removes per-candidate compatibility queries, not all possible ORM queries. In-memory filtering costs O(n), followed by bounded Top-N selection via TopNSelector, O(f log(k + 1)) comparisons and O(k) auxiliary retained entries for k=min(topN,f), sorting only the selected k items; this excludes database work. Distance normalization still considers all feasible candidates.

## Deferred technical debt

Database and Java Top N and weight-sum validation differ; current valid settings are unaffected. Missing XYZ uses the X adjustment; coefficients are heuristic. Class C can still favor closer locations under default weights. Scores are relative to the feasible set, and exact floating-point comparisons govern ties. Configuration/classification snapshots and isolated simulation state remain necessary for experiments.

## Optional forecast

The live weighted strategy can incorporate the optional demand forecast described in [forecast requirements](../requirements/demand-forecast.md); the frozen experimental protocol retains its original ranking definition.
