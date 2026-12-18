# E4/E5 recommendation and receiving traceability

Source: BA_Maksim_Darvin.pdf, Appendix A, pp. 27–29; NFR1, NFR6, NFR7. Updated: 1 December 2026, project archive (13)(1). Implementation review and previously supplied manual evidence; no new application or test execution.

| Story | Implementation and evidence | Remaining acceptance work |
|---|---|---|
| US4.1 Must | RecommendationService, three strategies, topN 1–100, empty state and deterministic ranking; repeated requests previously checked | Default topN now read from settings; local p95 passed at 1,000 locations; largest final experiment size still to be confirmed |
| US4.2 Must | WeightedScoreCalculator ABC/XYZ and distance curves; existing calculator/scenario tests, previously reported passing | Experimental KPI improvement not established |
| US4.3 Must | Shelf-life urgency and outbound access tier; neutral factor for long shelf life; prior short-life and expiry scenarios | SI1 experimental measurement pending |
| US4.4 Must | RecommendationCard and ScoreBreakdown; backend explanations and weighted contributions, three-decimal display | SI2 reached 100% in MEDIUM validation. Human understanding awaits SI3. |
| US4.5 Must | B1 receiving distance, B2 ABC tier and outbound distance, shared feasibility and interface, deterministic ties | Freeze zone boundaries in experiment protocol |
| US4.6 Could | PostgreSQL default weights, validated by WeightedScoreConfig | Manager editing, versioned change workflow and reset not implemented |
| US5.1 Must | Register then recommend on same screen; field validation and retry for existing batch | Catalog dropdown passes the selected product ID |
| US5.2 Must | All ranked cards show free and projected remaining capacity, inline explanations | Formal NFR6 usability assessment pending |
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

Batch 37 returned 37 feasible locations for all strategies. Configured Top N of 3 returned three items for each strategy; explicit 7 returned seven weighted items; restored default 5 returned five. Shared weighted scores and ordering remained unchanged. Boundary and regression tests were reported passing by the developer. See [performance evidence](../testing/recommendation-performance.md). CI for the final commit is pending.
