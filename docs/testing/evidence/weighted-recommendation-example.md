# Weighted Score explanation — SI3 moderator answer key

## Scenario A — standard recommendation (actual UI)

[Recommendation](si3/a-recommended-location.webp) · [Score breakdown](si3/a-score-breakdown.webp)

| Factor | Normalized score | Weighted contribution |
|---|---:|---:|
| Distance | 1.000 | 0.500 |
| ABC/XYZ classification | 1.000 | 0.200 |
| Shelf-life accessibility | 0.500 | 0.075 |
| Volume fit | 0.360 | 0.054 |
| **Total** | | **0.829** |

The highest-ranked location is DF-01 (5 m; Best match). Q1: find the explanation below the location heading, in Score breakdown or Algorithm explanation. Q2: Distance (0.500 contribution, not merely the largest normalized score; both Distance and ABC/XYZ are 1.000 normalized). Q3: free capacity 100 dm³ / 75 kg before placement, 64 dm³ / 57 kg after placement. The implied batch volume and weight are 36 dm³ and 18 kg respectively.

## Scenario B — trade-off between criteria (actual UI)

The final ranking for batch 15981 (`SI3-B-001`, SKU `BULK-01`), after correction of SI3-NEAR's capacity, is:

| Rank | Location | Distance (m) | Distance contribution | ABC/XYZ contribution | Shelf-life contribution | Volume fit contribution | Weighted Score (displayed) | Remaining capacity (dm³ / kg) |
|---:|---|---:|---:|---:|---:|---:|---:|---|
| 1 | SI3-FIT | 12 | 0.489 | 0.076 | 0.075 | 0.130 | **0.769** | 300 / 130 |
| 2 | SI3-NEAR | 10 | 0.500 | 0.072 | 0.075 | 0.024 | **0.671** | 10100 / 880 |
| 3 | SI3-FAR | 100 | 0.000 | 0.168 | 0.075 | 0.024 | **0.267** | 10100 / 880 |

Evidence: [SI3-FIT](si3/b-rank-1-fit.webp), [SI3-NEAR](si3/b-rank-2-near.webp), [SI3-FAR](si3/b-rank-3-far.webp). Q4: SI3-FIT is 2 m farther but its volume-fit advantage (+0.106 in displayed contributions) offsets its distance disadvantage (-0.011). ABC/XYZ contributes an additional +0.004 in the displayed values; shelf-life contributions are equal. The displayed total difference is +0.098. These rounded contributions do not exactly sum to the displayed totals: the first card explicitly shows a display-rounding adjustment of -0.001. The comparisons use displayed contributions, not a change to the underlying score formula.

## Scenario C — missing expiry (moderator-reported)

Q5: the expected and reported interpretation is that the missing expiry date is handled with a neutral normalized shelf-life score of 0.500. The W1 shelf-life weight is 0.150; hence the weighted contribution is 0.075. It does not by itself exclude an otherwise feasible batch. The UI implementation contains the notice `Expiry date unavailable; neutral shelf-life score used.` The correct interpretation was reported by P01; P02 required a hint and scored 0. The screenshot of this scenario was not supplied, so these statements are not an independently inspected capture of C. A shelf-life score of 0.500 in a known-long-expiry scenario is not evidence that the expiry was missing.

## Historical W1 simulator example (not a human assessment)

Simulator S3 / MEDIUM, seed 121, snapshot 2026-12-06, batch SIM-BATCH-000043, SKU SIM-SKU-000263, SHIPPING, B/X, expiry 2027-01-02. Both locations passed the shared feasibility check.

| Weighted contribution | SIM-LOC-000039, #1 | SIM-LOC-000072, #2 |
|---|---:|---:|
| Distance | 0.500000 | 0.487013 |
| Class | 0.120000 | 0.125195 |
| Expiry | 0.082500 | 0.082305 |
| Volume | 0.004905 | 0.005519 |
| Total | 0.707405 | 0.700032 |

The first location is 11 m from shipping and the second 13 m. Its distance advantage of approximately 0.013 outweighs the other location's class and volume advantages, giving a gap of about 0.0074. This earlier example established numerical consistency, not user understanding; it is not the final Q4 pair.

See the [completed SI3 session](SI3-session.md) for the actual participant outcomes and limitations.
