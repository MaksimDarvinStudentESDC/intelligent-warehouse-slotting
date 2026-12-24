# NFR2 — Asynchronous execution, progress and strategy runtime

**Acceptance status: Verified within the documented scenario (author-confirmed historical observation).**

**Evidence date:** 22 December 2026. **Release regression date:** 24 December 2026.

**Historical source:** explanatory note, Appendix 4 (experiment verification table) and Appendix 5 (NFR2 criterion). The historical working tree was not a clean release.

## Requirement and observed outcome

If an experiment takes longer than 10 seconds, execution runs in the background, progress is displayed, and the runtime of all three strategies is recorded and reported.

| Check | Historical evidence | Result |
|---|---|---|
| Background execution | MEDIUM/TUNING experiment; roughly 40 seconds end to end | Author-confirmed |
| Progress | Visible progress updated while the experiment was running | Author-confirmed |
| Completion | 15/15 scenario runs completed; zero failed or invalid | Author-confirmed |
| Status requests | HTTP 200 | Author-confirmed |
| Runtime | The UI displayed runtimes for all three strategies | Author-confirmed |

The source record does not retain individual HTTP response bodies, polling timestamps, progress screenshot sequence or the three exact runtimes. They are not reconstructed here. The approximately 40 seconds describes the observed experiment, not a server latency guarantee. This is not a new measured run on the final release.

## Release regression

Release Candidate: **3ed9ab23c0b454b9cfce4c50f3b0754f602eb875**, branch main.

On 24 December 2026 the full Maven verification completed with 382/382 tests and no failures, errors or skips. ExperimentServiceTest passed 4/4, covering experiment queueing, invalid inputs, status and results. The exact class-level record is in [backend-test-classes.csv](../final-release/backend-test-classes.csv). This is supporting regression evidence, not a fresh timed UI observation.

Frozen strategy runtime statistics for the independent validation study are available in [stage5/summary.csv](../../../experiment/stage5/summary.csv). Their time measurements are separate from the MEDIUM/TUNING observation above.

## Reproduction on a test environment

1. Sign in as a planner or manager and open Compare strategies.
2. Select MEDIUM and TUNING, use the configured test scenario settings, and launch the experiment.
3. If runtime exceeds 10 seconds, observe background execution and progress while polling status.
4. Save start/end timestamps, status responses with sensitive data removed, final completion counters, and the three displayed runtimes. Record the tested release SHA.

A release-specific timed UI replay may be added later; the retained evidence currently supports the historical check.
