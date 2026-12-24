# SI3 — Independent usability assessment (24 December 2026)

**Outcome: achieved within the assessed sample.** Two independent general users completed five tasks using the actual recommendation UI. Both reached the pre-session individual threshold of at least four correct, unassisted answers out of five. SI3 = 2/2 (100%); item-level accuracy = 9/10 (90%). One participant required a hint on Q5; that response is scored 0, not 1.

## Scope and protocol

| Field | Recorded value |
|---|---|
| Session date | 2026-12-24 (reported by the project author; UI evidence from the same date) |
| Participants | P01 and P02; independent general users without specialist logistics knowledge; not warehouse operators or domain experts |
| Interface | Receive Batch / Ranked locations, Optimized — Weighted Score (W1); forecast horizon left empty in the prepared test procedure |
| Method | Five questions across three prepared UI scenarios; no coaching for scored answers; correct unassisted answer = 1, incorrect or assisted answer = 0 |
| Threshold | At least 4/5 per participant (80%), specified in the pre-session protocol; BA target is a clear majority of participants. No separate supervisor approval record was supplied. |
| Version / provenance | The prior release verification identifies code commit `3ed9ab23c0b454b9cfce4c50f3b0754f602eb875` (see [final release evidence](final-release/README.md)). The exact running revision of the SI3 session was not independently captured. Do not equate this evidence with a commit-specific automated run. |

Use the [participant question sheet](SI3-questions.md) without the [moderator answer key](weighted-recommendation-example.md). Assess Q1–Q3 using scenario A, Q4 using B and Q5 using C. For Q4, the farther candidate must actually rank above the closer candidate; the participant must identify the compensating factor and independently compare the weighted contributions. For Q5, a candidate must display the relevant missing-data warning. Keep all five items in the denominator; if a scenario was not shown or cannot be assessed, the session is incomplete rather than silently dropping a question. Response time was not a scoring criterion. A hint invalidates that item's independent score even if the answer is eventually correct. The developer's own understanding is not counted.

## Tasks and evidence

| Scenario | Task / test data | Evidence |
|---|---|---|
| A | Standard recommendation: prepared with `DEMO-AX`, quantity 12, 90-day expiry; intended batch code `SI3-A-001` (product and batch code are not visible in the supplied card crops). Rank 1 DF-01, distance 5 m, weighted score 0.829, free capacity 100 dm³ / 75 kg, projected capacity 64 dm³ / 57 kg. | [Card](si3/a-recommended-location.webp), [full breakdown](si3/a-score-breakdown.webp) |
| B | Actual batch `SI3-B-001` (ID 15981), product `BULK-01` — Bulk Food Ingredient Crate, quantity 1, receipt 2026-12-24, expiry 2027-03-24. After correction, SI3-FIT at 12 m ranks above SI3-NEAR at 10 m; three feasible candidates. | [Rank 1](si3/b-rank-1-fit.webp), [rank 2](si3/b-rank-2-near.webp), [rank 3](si3/b-rank-3-far.webp). See [answer key](weighted-recommendation-example.md). |
| C | Missing expiry: prepared as `SI3-C-001`, `BULK-01`, quantity 1, blank expiry, Weighted Score. The moderator reported the response 0.500 neutral factor / 0.075 contribution. The batch code and the Q5 warning are not visible in the supplied screenshots. | Moderator-reported participant answers; screenshot for C not supplied. A/B screenshots do not prove the missing-expiry state. |

Classification Run #1 used 2026-11-21 through 2026-12-30, A 80%, B 15%, C 5%. The screenshot shows `BULK-01` classified C (no data), insufficient XYZ data, zero picks. This is a UI assessment fixture, not a validation of demand history or a forecast. [Classification screenshot](si3/00-classification-run.webp).

Before the assessed B scenario, the entered SI3-NEAR volume capacity was 1,200 dm³ rather than 12,000 dm³. The system correctly excluded it: only SI3-FIT and SI3-FAR were feasible. The moderator corrected the test data and reopened the pending batch; the final screenshots show SI3-NEAR at 12,000 dm³ and three feasible locations. This is a fixture-input issue, not an application defect or an assessed answer. Preserve the [preflight capacity screenshot](si3/01-preflight-location-capacity.webp) and [initial two-candidate result](si3/02-preflight-batch-b-two-candidates.webp) separately from the final result.

## Anonymized responses and scores

The project author supplied P01's answers in Russian and reported P02's answers as identical for Q1–Q4, without hints. The author confirmed that both independently compared weighted contributions for Q4. P02 needed a hint for Q5. No names or other identifying details were collected in this record. P02's exact wording and the text of the hint were not supplied; do not treat the summaries as verbatim transcripts. English translations of P01's supplied answers accompany the original wording.

| Item | P01 — reported answer | Score | P02 — moderator's summary | Score |
|---|---|---:|---|---:|
| Q1 | “Системой рекомендована DF-01, объяснение выбора находится ниже названия, а также в score breakdown” — DF-01; explanation below its name and in Score breakdown. | 1 | Same answer, independently (reported). | 1 |
| Q2 | “Distance” — the distance criterion. | 1 | Same answer, independently (reported). | 1 |
| Q3 | “64 dm³ · 57 kg” — projected remaining capacity. | 1 | Same answer, independently (reported). | 1 |
| Q4 | “ABC/XYZ classification и Volume fit у первой ячейки выше, в основном первая ячейка выигрывает за счёт соответсвия объёму” — ABC/XYZ and volume fit are higher for the first candidate; volume fit is the main advantage. Independent comparison of contributions confirmed by the author. | 1 | Same interpretation; independent comparison of contributions confirmed by the author. | 1 |
| Q5 | “Система использовала нейтральную оценку 0.500, взвешенный вклад составил 0.075.” — a neutral score of 0.500 with a weighted contribution of 0.075. | 1 | Required a hint before answering; not independently correct. The exact final wording was not provided. | 0 |
| **Total** | | **5/5** | | **4/5** |

## Calculation and conclusion

| Participant | Independent correct answers | Individual score | Threshold (>= 4/5) |
|---|---:|---:|---|
| P01 | 5/5 | 100% | Pass |
| P02 | 4/5 | 80% | Pass |

- SI3 (participant-level, primary) = participants meeting the 4/5 threshold / assessed participants × 100% = 2/2 × 100% = **100%**. The BA clear-majority target is met in this sample.
- Independent item-level accuracy (supplementary, not SI3) = (5 + 4) / (2 × 5) × 100% = **90%**. Q1–Q4: 2/2 independent answers each; Q5: 1/2.
- The ranking, weighted-factor explanation and projected capacity were understood by both participants. One participant did not independently interpret the neutral treatment of a missing expiry date. Make the neutral-score warning more immediately discoverable in a future UX iteration; no application change or retest is claimed here.
- The recommendation is visible in the same main receiving flow after registration; the batch and recommendations are visible together in the B preflight screenshot. No additional navigation is necessary to see a ranking and its explanations. This supports NFR6 in conjunction with the limited human assessment.

## Limitations and evidence integrity

Two convenience-sampled general users are not a representative sample of warehouse operators. This is a small exploratory usability assessment, not an expert review, production trial, statistical generalization or proof of operational efficiency. No session recordings, demographic characteristics, response times or verbatim P02 transcript were supplied. The exact running revision and screenshot of scenario C remain unavailable in the supplied evidence; Q5 and the session conduct are documented from the moderator's report. A repeat with domain users, captured C evidence and a recorded running revision would strengthen traceability. The separate Stage 5 synthetic validation and its optimization outcome (Partially achieved) are unchanged.

The eight supplied WebP files are retained byte-for-byte, with a [SHA-256 manifest](si3/source-sha256.txt) for integrity verification. The file names distinguish setup/preflight from scored scenarios. From this evidence directory, run `cd si3` then `sha256sum -c source-sha256.txt` (or use PowerShell `Get-FileHash -Algorithm SHA256` and compare against the manifest).

## Historical technical check (before the human evaluation)

The previously recorded S3 seed 121 simulator example had SIM-LOC-000039 ranked first; Distance contributed 0.500 and projected capacity was 886.048 dm³ / 960.500 kg. The nearer candidate won and classification and expiry were both known. It could not serve as the Q4 or Q5 test pair. That technical check verified explanation availability and consistency, not human comprehension; it is retained in the [moderator answer key](weighted-recommendation-example.md) for historical comparison.
