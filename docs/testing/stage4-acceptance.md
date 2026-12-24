# Stage 4 recommendation acceptance

Run date: 2026-12-06. Code base: project archive (18) with the US2.1/US2.2 update. The display-rounding change was verified separately in Vitest.

## Performance protocol

Spring Boot 3.5.7, Java 25.0.1 and PostgreSQL 16.8 on an isolated Linux x86-64 executor. The HTTP client and application used loopback with persistent connections. The synthetic warehouse had 1,000 active locations and three storage tiers. C1 was an ungrouped product, C2 was compatible with the occupier, and C3 was incompatible with the occupier. Three locations failed volume, weight, or dimensional criteria. The fourth constraint failure in C3 was incompatibility. The fixture isolates recommendation latency at the maximum location count and uses a small catalog and light occupancy.

Fixed series per strategy and scenario: C1, C2, C3 for each of nearest feasible, pick frequency and weighted score, with 15 warmup and 100 measured serial GET requests, Top N = 5. Each of four constraint-detail cases also used 15 warmup and 100 measured serial GET requests. Times cover request through complete response body. P95 uses nearest rank within each 100-request series. The NFR1 limit is 1,000 ms.

| Endpoint | Scenario | Strategy | Requests | P95 (ms) | Max (ms) |
|---|---|---|---:|---:|---:|
| recommendation | C1 | nearest_feasible | 100 | 21.70 | 50.94 |
| recommendation | C1 | pick_frequency | 100 | 18.25 | 45.11 |
| recommendation | C1 | weighted_score | 100 | 13.39 | 17.72 |
| recommendation | C2 | nearest_feasible | 100 | 15.65 | 49.49 |
| recommendation | C2 | pick_frequency | 100 | 10.27 | 12.96 |
| recommendation | C2 | weighted_score | 100 | 11.52 | 16.77 |
| recommendation | C3 | nearest_feasible | 100 | 15.57 | 33.86 |
| recommendation | C3 | pick_frequency | 100 | 13.64 | 16.72 |
| recommendation | C3 | weighted_score | 100 | 12.65 | 16.83 |
| constraint | DIMENSIONS_EXCEEDED | — | 100 | 2.75 | 4.57 |
| constraint | INCOMPATIBLE_PRODUCTS | — | 100 | 1.95 | 5.05 |
| constraint | INSUFFICIENT_VOLUME | — | 100 | 2.00 | 2.84 |
| constraint | INSUFFICIENT_WEIGHT_CAPACITY | — | 100 | 2.47 | 7.67 |

All 900 recommendation requests and 400 constraint-detail requests succeeded. [Raw measurements](evidence/stage4-http-measurements.csv). The results describe this serial workload and environment.

## Acceptance checks

- **US3.1:** excluded the locations with insufficient volume, insufficient weight capacity and excessive dimensions. The direct constraint endpoint returned the corresponding reason codes. The C3 case also confirmed exclusion and the code for incompatible inventory.
- **US4.1:** verified configured default Top N = 5, explicit Top N = 2 and 100, stable result prefixes, repeatability, descending weighted score, and 0 feasible locations with an empty list. The frontend displays an explicit message for the empty result.
- **US4.4:** checked explanations on 900 returned entries across the nine scenario/strategy combinations. Raw weighted factor contributions summed to the total within floating-point tolerance for 300 weighted entries. The API total is used for ranking. The frontend shows the display-rounding difference only when the rounded values require it.
- **SI3 at the 2026-12-06 technical run:** human assessment had not yet been performed. The technical checks establish explanation availability and numerical consistency, not participant comprehension. A subsequent independent usability assessment on 2026-12-24 is documented below.

## SI3 operator checklist

Show an operator a weighted recommendation with at least two feasible locations, without coaching. Ask the operator to locate the relevant information and answer each question. Record each response and whether it is correct or incorrect. If an operator is unavailable, the BA allows an expert checklist using the same items.

1. Which location is ranked first, and where does the interface explain its ranking?
2. Which factor contributes most to its score, based on the displayed weighted contributions?
3. How much volume and weight would remain if the batch were placed there?
4. Why can a location farther away have a higher overall score?
5. If the card says classification or expiry was unavailable, how was that factor handled? Ask this on a card with the relevant notice.

Record the number of correct items out of five and note any misunderstanding. Agree the formal threshold before the main usability assessment, as described in the BA.

## Follow-up — SI3 (24 December 2026)

Two independent general users without specialist logistics knowledge completed the five-item checklist using three real UI scenarios. P01 scored 5/5 and P02 scored 4/5 (Q5 required a hint and was not credited). Both met the pre-session threshold of at least 4/5: SI3 = 2/2 (100%); independent item-level accuracy = 9/10 (90%). The [completed session](evidence/SI3-session.md) contains the anonymized answers, scenario evidence, and limitations (small non-domain sample, moderator-reported Q5 without a supplied screenshot, exact running revision not captured). It supports explanation usability (US4.4, US5.2, NFR6) in this limited assessment, without altering the historical technical performance measurements.
