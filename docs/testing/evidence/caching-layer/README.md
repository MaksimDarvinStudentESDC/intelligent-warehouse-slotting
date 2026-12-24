# Caching layer — backend validation evidence

Date: 23 December 2026.

The verification snapshot includes the prior API error-handling changes and the new caching layer. The source checksums are recorded in `source-sha256.txt` (not a Git commit hash). No production data was used.

## Environment and execution

- Spring Boot 3.5.7, Caffeine 3.2.2, Java 25.0.5.1 (Corretto), PostgreSQL 17.5.
- All backend production and test sources were compiled with Java 25. Dependencies were resolved from the existing runtime/test artifact set plus Spring Cache/Caffeine dependencies at the Boot-managed versions.
- JUnit Platform Console Launcher 1.12.2 ran the full backend suite against an isolated PostgreSQL server. The test database helper applied Flyway migrations in independent schemas; no tests skipped.
- JaCoCo agent collected execution data; JaCoCo CLI generated the XML/CSV reports for compiled backend classes.
- This is a direct JUnit/JaCoCo run, not a Maven/Surefire or CI run. A local `mvn clean verify` and deployment verification are still required. Grafana dashboard JSON was checked structurally; the Grafana UI was not launched in this validation.

## Results

| Measurement | Result |
| --- | ---: |
| Tests discovered / passed | 403 / 403 |
| Failures / skips | 0 / 0 |
| New caching tests | 8 passed |
| Overall line coverage | 92.02% (2514 / 2732) |
| Overall branch coverage | 81.55% (1229 / 1507) |
| Caching configuration line coverage | 100% (14 / 14) |
| Caching configuration branch coverage | 100% (6 / 6) |

See `test-summary.txt`, `tests.csv`, `jacoco.xml` and `jacoco.csv`.

## Measured configuration reads

In the integration test, the same validated configuration was loaded 20 times in each mode using the real StrategyConfigRepository and PostgreSQL JDBC queries.

| Metric | Cache disabled | Cache enabled |
| --- | ---: | ---: |
| Configuration loads requested | 20 | 20 |
| Configuration database queries | 20 | 1 |
| Cache hits | N/A | 19 |
| Cache misses | N/A | 1 |
| Returned configuration | W1 | W1 |

The measured configuration-query reduction is 95% in this controlled workload. This does **not** establish a 95% improvement in end-to-end recommendation latency or total database queries. The Micrometer Prometheus registry emitted the actual counter and gauge lines in `cache-metrics.txt`. The test also verified uncached default topN reads and immediate reload after clearing the cache following a database default-profile switch. The unit tests independently verify expiration, concurrency and failure handling.

## Test mapping

| ID | Scenario | Test |
| --- | --- | --- |
| CACHE-01 | Repeated reads, fixed key, statistics and maximum size | repeatedRequestsUseOneDatabaseLoadAndRecordStatistics |
| CACHE-02 | Write-based TTL expiry despite a recent hit | expirationIsBasedOnWriteAndReloadsEvenAfterARecentHit |
| CACHE-03 | Eviction and fresh load | clearingCacheAllowsImmediateReload |
| CACHE-04 | Missing/invalid configuration not cached | missingOrInvalidConfigurationIsNotCached |
| CACHE-05 | Eight concurrent cold calls, single database read | concurrentColdRequestsShareOneDatabaseLoad |
| CACHE-06 | Disabled cache bypass | disabledCacheMakesEveryReadReachTheRepository |
| CACHE-07 | Valid TTL bounds and invalid TTL rejection | invalidTtlIsRejectedInsteadOfCreatingUnboundedCache |
| CACHE-08 | Real PostgreSQL A/B reads, Prometheus metrics, live topN and profile refresh | realDatabaseReadsAreReducedAndPrometheusReportsHitsAndMisses |

All passed. The cache uses a local bounded TTL rather than distributed invalidation. The strategy formula and live warehouse inputs are unchanged.
