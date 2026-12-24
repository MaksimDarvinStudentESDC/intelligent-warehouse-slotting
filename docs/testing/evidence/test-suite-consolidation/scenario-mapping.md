# Test-suite consolidation — scenario traceability

Baseline: the validated caching-layer snapshot (403 discovered and executed JUnit tests; see [historical evidence](../caching-layer/README.md)). No application source, API, database migration, test infrastructure, CI workflow or JaCoCo gate was modified. Seven test files changed. The 80% line coverage gate in the existing Maven POM remains intact.

## Consolidation decisions

| Test class | Before | After | Change |
| --- | ---: | ---: | ---: |
| PickFrequencyStrategyTest | 16 | 6 | -10 |
| PickFrequencyZoneResolverTest | 11 | 6 | -5 |
| NearestFeasibleStrategyTest | 5 | 3 | -2 |
| StrategyComparisonTest | 5 | 2 | -3 |
| WeightedScoreScenarioTest | 6 | 4 | -2 |
| ClassificationCalculatorTest | 7 | 6 | -1 |
| TopNStrategyParityTest | 3 | 3 | 0 |
| **Affected classes** | **53** | **30** | **-23** |

The changes remove redundant ranking examples in favor of existing stronger full-sort parity assertions (including an additional limit of 2) and consolidate closely related checks of the same API or ranking response. They do not disable, skip, or filter out tests. The security authorization matrix and input/security tests, API handlers, PostgreSQL integration and concurrency checks, caching tests, simulation and KPI tests, performance-bound tests, and remaining tests are unchanged.

## Removed or consolidated test methods

The following lists the affected scenarios and the continuing tests that cover their behavior. Consolidation reduces independently reported test method counts; it does not mean each old fixture still runs separately.

| Previous method(s) | Continuing coverage / rationale |
| --- | --- |
| PickFrequencyStrategyTest.shouldPrioritizeTargetTierForClassA, shouldPrioritizeTargetTierForClassB, shouldPrioritizeTargetTierForClassC, shouldSortTargetTierLocationsByDistance, shouldSortByLocationIdWhenDistancesAreEqual | TopNStrategyParityTest.pickFrequencyMatchesIndependentFullSortForAllAbcClassesAndFlows independently sorts the 112-location dataset across every ABC class, missing classification, both outbound flows, ties and five Top-N limits. |
| PickFrequencyStrategyTest.shouldReturnCorrectStrategyKey, shouldIncludeClassificationAndTargetTierInExplanation, shouldPropagateLocationVersion, shouldReturnNullScoreBreakdown | shouldPreservePickFrequencyResponseContract checks all four properties on one ranked item, with a nonzero location version. |
| PickFrequencyStrategyTest.shouldRespectTopNLimit, shouldRetrieveClassificationOnlyOncePerRanking | shouldRespectTopNLimitAndLoadClassificationOnce checks both sequential ranks and exactly one classification lookup on one ranking call. |
| PickFrequencyStrategyTest.shouldReturnEmptyWhenNoFeasibleLocationsExist, shouldReturnEmptyWhenTopNIsZero | shouldReturnEmptyWithoutClassificationLookupWhenRankingIsUnnecessary checks both input conditions and that classification is never queried. |
| PickFrequencyZoneResolverTest.shouldResolveClassA, shouldResolveClassB, shouldResolveClassC, shouldNormalizeAbcClassification | shouldResolveEveryAbcTargetAndNormalizeInput retains all four values using grouped assertions. |
| PickFrequencyZoneResolverTest.shouldResolvePickingAccessTier, shouldResolveShippingAccessTier | shouldResolveAccessTierForBothOutboundFlows checks both flows against the same location. |
| PickFrequencyZoneResolverTest.shouldMatchTargetTier, shouldNotMatchDifferentTargetTier | shouldDistinguishMatchingAndNonMatchingTargetTiers retains matching and nonmatching cases. |
| NearestFeasibleStrategyTest.ranksByReceivingDistanceAndIgnoresOutboundDistances, preservesResponseContract | ranksByReceivingDistanceAndPreservesResponseContract checks ranking, receiving-only distance, fractional distance, strategy key, location identity/version, explanation, score breakdown and sequential ranks from one call. |
| NearestFeasibleStrategyTest.topNLimitsResultsAndRanksAreSequential | TopNStrategyParityTest.nearestFeasibleMatchesIndependentFullSortIncludingTiesAndVersions tests exact reference order, rank and limit, including limit 2. |
| StrategyComparisonTest.bothStrategiesRespectTopNAndReturnOnlyInputCandidates | TopNStrategyParityTest nearest and weighted tests check the exact reference prefix with distinct IDs, order, count and ranks for each limit; only the distinct cross-strategy decisions remain in StrategyComparisonTest. |
| StrategyComparisonTest.identicalDistancesAndVolumeFitsProduceConsistentOrder | NearestFeasibleStrategyTest.equalDistanceUsesIdNotCodeOrInputOrder and WeightedScoreStrategyTest.equalScoresUseDistanceThenIdForStableOrdering directly check ties, with full-order parity providing additional coverage. |
| StrategyComparisonTest.bothStrategiesReturnEmptyForNoFeasibleCandidates | NearestFeasibleStrategyTest.emptyCandidatesReturnEmptyRecommendations and WeightedScoreStrategyTest.returnsEmptyWhenNoFeasibleLocations retain direct empty-set tests. |
| WeightedScoreScenarioTest.missingClassificationAndExpiryAreExplicitlyNeutral | WeightedScoreCalculatorTest.missingClassificationAndExpiryAreNeutral checks both 0.5 factors and missing/unknown flags; WeightedScoreStrategyTest.missingClassificationAndExpiryAreReportedAsNeutral also verifies the emitted explanation. |
| WeightedScoreScenarioTest.expiredBatchIsRejected | WeightedScoreCalculatorTest.invalidInputsAreRejected includes a date one day before evaluation; WeightedScoreStrategyTest.explicitEvaluationDateControlsExpiryScoreAndRejection verifies ranking rejection. |
| ClassificationCalculatorTest.abcUsesShareBeforeCurrentProduct, zeroTotalPicksBelongsToC | abcUsesShareBeforeCurrentProductAndHandlesZeroDemand retains all ABC boundary and zero-demand assertions. |

All other test methods remain unchanged. Historical evidence is preserved, rather than rewriting the earlier 403-test run.
