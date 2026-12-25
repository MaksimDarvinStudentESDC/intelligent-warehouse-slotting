# Distributed tracing — verification evidence

Date: 23 December 2026.

The verification snapshot includes the prior API error handling, caching layer and consolidated 380-test suite. All existing test files are unchanged. Two new JUnit tests cover tracing. No production data was used.

## Environment and test execution

- Spring Boot 3.5.7; Micrometer Tracing 1.5.5; OpenTelemetry 1.49.0; Caffeine 3.2.2.
- Corretto Java 25.0.5.1; PostgreSQL 17.5; JUnit Platform Console Launcher 1.12.2; JaCoCo agent/CLI.
- The backend and tests were compiled from sources with the existing runtime/test artifact set plus Boot-managed tracing/AOP libraries and the test-only OTLP protobuf decoder. Full suite executed against an isolated PostgreSQL server with Flyway schemas.
- The workspace uses a direct JUnit/JaCoCo run, not Maven/Surefire or GitHub Actions. Maven and local/deployed Compose checks must be confirmed by the author.

| Measurement | Result |
| --- | ---: |
| Tests discovered / passed | 382 / 382 |
| Failures / skips | 0 / 0 |
| New tracing tests | 2 / 2 |
| Overall line coverage | 91.94% (2555 / 2779) |
| Overall branch coverage | 81.54% (1237 / 1517) |
| Previous line / branch coverage | 92.02% / 81.55% |
| Existing Maven line coverage gate | 80% (unchanged) |

See `tests.csv`, `test-summary.txt`, `jacoco.xml` and `jacoco.csv`. The source manifest records the validated snapshot, not a Git commit hash.

## Actual OTLP export and integration checks

The PostgreSQL-backed test started a real HTTP server with Boot tracing enabled and 100% sampling, then used a random-port local collector to decode actual protobuf ExportTraceServiceRequest messages. It verified that HTTP spans continue W3C incoming context, child spans follow business and data-access operations, the cache-hit trace has no database configuration read, HTTP 400 business rejection has an ERROR span, the CSV background job is a child of the submitting span, and log MDC includes trace and span identifiers. It checked the service resource name and absence of the synthetic private marker, JWT strings, raw URL, exception message and stacktrace attributes. The no-op test verifies unchanged results/exceptions and executor behavior when tracing is disabled.

The focused run emitted the following trace counts, including automatic Spring Security spans:

| Request | Spans |
| --- | ---: |
| Weighted Score cache miss | 13 |
| Weighted Score cache hit | 12 |
| Invalid strategy (HTTP 400) | 7 |
| CSV submission and processing | 8 |

Counts may vary with security configuration and strategy. This is diagnostic evidence rather than a latency benchmark. The full run also executed the tracing integration test. Evidence in `otlp-evidence.txt` and `log-correlation.json` is extracted from the focused test using only synthetic event/outcome/trace identifiers; no raw payload or token is included.

## Real Tempo 2.9.0 smoke test

Separately, the official Tempo 2.9.0 Linux binary was started with the delivered single-node config adapted to private workspace paths/ports and explicit loopback memberlist settings (now included in deployment config). Its readiness endpoint returned ready. The four traces captured from the real OTLP exporter were replayed unchanged over HTTP to its OTLP endpoint and all four queried by Trace ID through its REST API. The cache-miss trace contained the configuration database span; the cache-hit trace did not. The CSV submission and processing spans were both returned. See `tempo-ingest-evidence.txt` for actual trace IDs and span names.

The shipped Tempo config passed its native config verification. YAML, Compose network/volume wiring, datasource UID references and the Loki regex were checked structurally, including matching an actual structured backend log line. The Docker Compose stack and live Grafana UI were not run in this workspace; the manual deployment and Grafana trace-to-logs navigation checks remain to be confirmed. Placement spans are instrumented; existing placement regression tests passed, while the placement trace itself is a separate manual visual check.

See [implementation and manual instructions](../../../architecture/distributed-tracing.md).

## Later author-reported visual check

After the initial workspace-level verification above, the author confirmed successful Placement Tracing, Async Import Tracing and trace/log correlation in Loki. This is author-reported manual follow-up, not a replacement for the original captured OTLP evidence or a new EC2 trace test. See the [final release report](../final-release/README.md) for later regression scope.
