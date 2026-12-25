# E4/E5 recommendation and receiving traceability

Source: BA_Maksim_Darvin.pdf, Appendix A, pp. 27–29; NFR1, NFR6, NFR7. Baseline implementation review: 1 December 2026, project archive (13)(1). SI3 follow-up added 24 December 2026 from the moderator’s reported independent user assessment and supplied UI captures. Other dated checks retain their original scope; no new automated test execution is claimed.

| Story | Implementation and evidence | Remaining acceptance work |
|---|---|---|
| US4.1 Must | RecommendationService, three strategies, topN 1–100, empty state and deterministic ranking; repeated requests previously checked | Default topN read from settings; [NFR9](../testing/evidence/performance/nfr9/README.md) remains Partial across historical scale checks; LARGE comparison incomplete |
| US4.2 Must | WeightedScoreCalculator ABC/XYZ and distance curves; existing calculator/scenario tests, previously reported passing | W1 reduced mean putaway distance and completed relocations on tested MEDIUM scenarios; B2 retained an advantage on frequency-weighted outbound distance. Overall outcome Partially achieved. |
| US4.3 Must | Shelf-life urgency and outbound access tier; neutral factor for long shelf life; prior short-life and expiry scenarios | SI1 measured; W1 short-life accessibility lagged both baselines in S1/S2. No general FEFO improvement established. |
| US4.4 Must | RecommendationCard and ScoreBreakdown; backend explanations and weighted contributions, three-decimal display | SI2 reached 100% in MEDIUM validation; human explanation understanding verified in the limited [SI3 assessment](../testing/evidence/SI3-session.md) (2/2 participants passed; limitations apply). |
| US4.5 Must | B1 receiving distance, B2 ABC tier and outbound distance, shared feasibility and interface, deterministic ties | Frozen [Stage 5 protocol](../experiment/stage5/frozen.md); retain fixed boundaries for comparisons |
| US4.6 Could | PostgreSQL default weights, validated by WeightedScoreConfig | Manager editing, versioned change workflow and reset not implemented |
| US5.1 Must | Register then recommend on same screen; field validation and retry for existing batch | Catalog dropdown and awaiting-batch editing implemented |
| US5.2 Must | All ranked cards show free and projected remaining capacity, inline explanations | Verified in the limited [SI3 assessment](../testing/evidence/SI3-session.md); both participants correctly interpreted projected capacity (2/2 on Q3). |
| US5.3 Must | Transactional confirmation, locks, version check, constraints and conflict refresh | PostgreSQL concurrency passed, forced rollback remains unverified; refresh operator-triggered; some conflict reasons generalized in UI |
| US5.4 Should | Alternative feasible location can be selected | Mandatory reason recorded in movement history |

## Manual evidence supplied during Stage 5

- Batch 13: all three strategies returned nine feasible candidates; first five capacity snapshots matched SQL. ST-02 free 120 dm³ / 75 kg, projected 60 dm³ / 45 kg. Weighted total 0.800; B1 distance 12 m, B2 and weighted distance 7 m.
- Batch 24: successful weighted placement at ST-02, movement 7, occupancy 60 dm³ / 30 kg; batch and movement rows verified.
- Batch 25: alternative ST-03 selected; SQL showed ST-03 occupancy 60 dm³ / 30 kg and ST-02 unchanged.
- Batch 27: placement at ST-02, movement 9, occupancy 120 dm³ / 60 kg. Batch 26 received stale conflict; refresh reduced feasible count from nine to eight and showed ST-03 first with no selection. SQL showed batch 26 awaiting putaway with zero movements and batch 27 placed with one movement.
- Duplicate batch code and server-error notices observed. Tests reported passing by the developer; no fresh coverage or CI result independently established here.

## Limitations

The stale scenario is sequential, not proof of concurrent safety. The demonstration changed live demo occupancy; do not assume earlier capacity snapshots remain current. Recommendation scores are not proof of KPI improvement. Registration requires expiry strictly after receiving date, while ranking/placement allow expiry on the evaluation date for existing batches. No new tests or application changes are included in this documentation patch.

## Stage 7 evidence

Batch 37 returned 37 feasible locations for all strategies. Configured Top N of 3 returned three items for each strategy; explicit 7 returned seven weighted items; restored default 5 returned five. Shared weighted scores and ordering remained unchanged. Boundary and regression tests were reported passing by the developer. See [performance evidence](../testing/recommendation-performance.md). At that stage CI was pending; the later [release run](../testing/evidence/final-release/README.md) succeeded.

## SI3 / NFR6 follow-up — 24 December 2026

| Requirement | Status (scope-limited) | Evidence / qualification |
|---|---|---|
| US4.4 — understandable explanation | Verified in the assessed sample | Technical availability and contribution consistency plus the independent SI3 assessment: 2/2 reached the threshold. Both understood Q1–Q4; P02 needed help with Q5. |
| US5.2 — ranked locations, reasons and available capacity | Verified in the assessed sample | A screenshot shows the ranked recommendation, explanation and projected remaining volume and weight; both participants answered Q3 correctly. |
| NFR6 (Should) — main-flow usability and explanation comprehension | Target achieved / verified in the assessed sample | Recommendations appear within the receiving flow, with no additional screens needed to see the ranking. SI3 = 100% (2/2 at least 4/5); item-level accuracy = 90% (9/10). |

[Detailed protocol, actual answers and evidence](../testing/evidence/SI3-session.md). The participants were general users, not domain specialists. This evidence does not establish usability for the entire target operator population. Scenario C was reported by the moderator without a supplied screenshot; the running revision was not captured. The missing-expiry warning is a candidate for improved discoverability. Other requirements and final optimization conclusions are unchanged.
