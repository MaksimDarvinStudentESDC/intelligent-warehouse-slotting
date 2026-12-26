# Stage 5 — Completed scale comparison (P2.14)

## Status and provenance

The exploratory scale check is complete: all nine paired LARGE datasets (seeds 401–409, three per scenario) have B1, B2 and frozen W1 results. The original seed 401 is preserved; seeds 402–409 were completed in December 2026 using the historical experiment source commit:

`5c4477e2cb64d4bb94852ffbeb931636d1b8cc18`

The author ran the historical commit in a detached Git worktree using Oracle Java 25.0.1 and Maven 3.9.15 on Windows 11. The run log confirms a successful backend compilation, followed by verified CSV triples for seeds 402–409. This is a historical experiment, not evidence that the final application commit was benchmarked. Seed 401 is the original observation; its measured elapsed time is retained.

- Terminal evidence: [scale-large-run-transcript.txt](../results/scale-large-run-transcript.txt) (the original supplied run transcript).
- Raw LARGE: [scale-large-complete.csv](../results/scale-large-complete.csv).
- Historical partial result: [scale-large-partial.csv](../results/scale-large-partial.csv). Retained for provenance, not added a second time.
- SMALL: [scale-small.csv](../results/scale-small.csv).
- MEDIUM: [relocation-limit-sensitivity.csv](../results/relocation-limit-sensitivity.csv), filtered to cap 10 only.
- Calculations: [summary CSV](../results/scale-comparison-summary.csv) (arithmetic means and sample SDs), [paired CSV](../results/scale-comparison-paired.csv) (W1 minus baseline per seed, with dataset hashes).

The supplied LARGE CSV matches the author's terminal transcript cell for cell, and all three seed-401 rows match the historical partial CSV. All three source sets pass checks for unique scenario/seed/strategy combinations, one dataset hash per seed, correct scenario and scale, cap 10, exactly one checkpoint per 100 arrivals, and accepted + rejected = arrivals. The nine datasets per scale have distinct hashes.

## Design

| Scale | Locations | SKUs | Arrivals/run | Seeds | Runs |
|---|---:|---:|---:|---|---:|
| SMALL | 50 | 100 | 200 | 401–409 | 27 |
| MEDIUM | 200 | 500 | 1,000 | 301–309 | 27 |
| LARGE | 1,000 | 5,000 | 10,000 | 401–409 | 27 |

Each scale includes S1 (ordinary load), S2 (high utilization), and S3 (higher short-life share). Each scenario has three fresh datasets and three strategy runs per dataset. All use the common relocation policy, checkpoint interval 100 and cap 10; the maximum moves per run are 20, 100 and 1,000 respectively. MEDIUM is the cap-10 subset of the follow-up sensitivity experiment, **not** the separate 30-dataset primary validation. SMALL and LARGE reuse seed IDs, not identical physical datasets. MEDIUM uses different seeds. Pairing is within scale and dataset; cross-scale contrasts are descriptive. No tuning or new strategy selection is performed.

KPI1 is the mean original putaway distance (receiving to location plus location to product destination). KPI2 is the number of completed relocation moves, not potential demand for moves. KPI1b_final is the frequency-weighted destination distance at final state, an exploratory proxy, not observed picking travel. SI1 measures end-state short-life batch accessibility, not full FEFO compliance. KPI3 is occupied volume utilization. KPI4 is the hard-constraint violation count; SI2 is explanation completeness.

## Results by scale (nine runs per strategy)

| Scale | Strategy | KPI1 (m) | KPI2 (moves) | Moves/100 arrivals | KPI1b_final (m) | SI1 (%) | KPI3 (%) | Relocation distance (m) |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| SMALL | B1 | 88.10 | 18.67 | 9.33 | 46.36 | 67.03 | 78.32 | 663.33 |
| SMALL | B2 | 87.67 | 17.78 | 8.89 | 26.79 | 73.42 | 78.32 | 455.67 |
| SMALL | W1 | 81.59 | 3.00 | 1.50 | 30.71 | 57.89 | 78.32 | 84.56 |
| MEDIUM | B1 | 89.65 | 97.44 | 9.74 | 46.67 | 74.45 | 78.33 | 3,539.44 |
| MEDIUM | B2 | 89.17 | 87.11 | 8.71 | 28.42 | 77.65 | 78.33 | 2,196.33 |
| MEDIUM | W1 | 84.90 | 21.44 | 2.14 | 33.50 | 51.50 | 78.33 | 711.11 |
| LARGE | B1 | 88.96 | 997.44 | 9.97 | 46.80 | 78.63 | 78.33 | 35,107.00 |
| LARGE | B2 | 88.11 | 710.22 | 7.10 | 30.69 | 71.86 | 78.33 | 17,695.89 |
| LARGE | W1 | 84.36 | 180.44 | 1.80 | 34.61 | 48.59 | 78.33 | 5,030.89 |

Each scale has equal scenario representation; the overall mean weights each of its nine datasets equally. All 81 strategy runs accepted all scheduled arrivals, with no rejected arrivals and zero recorded KPI4 violations. SI2 = 100% in every run. Total accepted arrivals across strategy runs: 302,400, of which 270,000 are LARGE. These counts include the same synthetic arrival sequence evaluated independently by each strategy.

## Results by scenario (three runs per strategy)

Cells are B1 / B2 / W1, averaged over the three seeds. Values are rounded only for display.

| Scale | Scenario | KPI1 (m) | KPI2 (moves) | KPI1b_final (m) | SI1 (%) |
|---|---|---:|---:|---:|---:|
| SMALL | S1 | 83.99 / 86.20 / 79.87 | 20.00 / 17.00 / 2.33 | 46.41 / 24.46 / 28.92 | 95.99 / 92.31 / 62.01 |
| SMALL | S2 | 93.42 / 89.29 / 85.72 | 16.00 / 16.33 / 2.00 | 46.16 / 28.39 / 33.88 | 62.52 / 71.63 / 46.03 |
| SMALL | S3 | 86.88 / 87.54 / 79.19 | 20.00 / 20.00 / 4.67 | 46.52 / 27.52 / 29.34 | 42.59 / 56.31 / 65.63 |
| MEDIUM | S1 | 87.30 / 88.02 / 83.51 | 100.00 / 91.00 / 16.67 | 46.22 / 26.97 / 31.74 | 97.18 / 99.22 / 58.50 |
| MEDIUM | S2 | 95.06 / 92.03 / 87.95 | 92.33 / 70.33 / 21.00 | 47.22 / 31.38 / 36.37 | 85.95 / 74.79 / 39.18 |
| MEDIUM | S3 | 86.59 / 87.45 / 83.23 | 100.00 / 100.00 / 26.67 | 46.56 / 26.91 / 32.38 | 40.22 / 58.94 / 56.82 |
| LARGE | S1 | 86.35 / 85.95 / 81.88 | 1,000.00 / 659.33 / 169.33 | 46.85 / 29.11 / 32.33 | 99.84 / 99.57 / 62.46 |
| LARGE | S2 | 94.35 / 91.09 / 88.77 | 992.33 / 471.33 / 182.00 | 47.12 / 35.19 / 38.57 | 95.72 / 51.49 / 28.07 |
| LARGE | S3 | 86.17 / 87.28 / 82.42 | 1,000.00 / 1,000.00 / 190.00 | 46.42 / 27.78 / 32.94 | 40.32 / 64.52 / 55.25 |

## Within-scale paired comparison

Mean paired differences W1 minus the named baseline across nine matched seeds per scale. Negative KPI1, KPI2 and KPI1b_final favor W1. Positive SI1 favors W1. The underlying per-seed differences are in the paired CSV; scenario means are obtainable by filtering its three matched rows.

| Scale | Baseline | Δ KPI1 (m) | Δ KPI2 | Δ KPI1b_final (m) | Δ SI1 (pp) | KPI1 wins | KPI2 wins |
|---|---|---:|---:|---:|---:|---:|---:|
| SMALL | B1 | -6.50 | -15.67 | -15.65 | -9.14 | 9/9 | 9/9 |
| SMALL | B2 | -6.08 | -14.78 | +3.92 | -15.52 | 8/9 | 9/9 |
| MEDIUM | B1 | -4.75 | -76.00 | -13.17 | -22.95 | 9/9 | 9/9 |
| MEDIUM | B2 | -4.27 | -65.67 | +5.08 | -26.15 | 9/9 | 9/9 |
| LARGE | B1 | -4.60 | -817.00 | -12.18 | -30.03 | 9/9 | 9/9 |
| LARGE | B2 | -3.75 | -529.78 | +3.92 | -23.27 | 9/9 | 9/9 |

Scenario-specific mean paired differences (W1 minus baseline), each based on three matched datasets:

| Scale | Scenario | Baseline | Δ KPI1 (m) | Δ KPI2 (moves) | Δ KPI1b_final (m) | Δ SI1 (pp) |
|---|---|---|---:|---:|---:|---:|
| SMALL | S1 | B1 | -4.12 | -17.67 | -17.49 | -33.97 |
| SMALL | S1 | B2 | -6.33 | -14.67 | +4.46 | -30.29 |
| SMALL | S2 | B1 | -7.70 | -14.00 | -12.27 | -16.49 |
| SMALL | S2 | B2 | -3.57 | -14.33 | +5.49 | -25.60 |
| SMALL | S3 | B1 | -7.69 | -15.33 | -17.18 | +23.04 |
| SMALL | S3 | B2 | -8.35 | -15.33 | +1.82 | +9.32 |
| MEDIUM | S1 | B1 | -3.79 | -83.33 | -14.48 | -38.68 |
| MEDIUM | S1 | B2 | -4.52 | -74.33 | +4.77 | -40.72 |
| MEDIUM | S2 | B1 | -7.11 | -71.33 | -10.84 | -46.77 |
| MEDIUM | S2 | B2 | -4.08 | -49.33 | +4.99 | -35.62 |
| MEDIUM | S3 | B1 | -3.35 | -73.33 | -14.18 | +16.60 |
| MEDIUM | S3 | B2 | -4.21 | -73.33 | +5.48 | -2.12 |
| LARGE | S1 | B1 | -4.47 | -830.67 | -14.52 | -37.38 |
| LARGE | S1 | B2 | -4.08 | -490.00 | +3.22 | -37.11 |
| LARGE | S2 | B1 | -5.58 | -810.33 | -8.56 | -67.65 |
| LARGE | S2 | B2 | -2.32 | -289.33 | +3.38 | -23.42 |
| LARGE | S3 | B1 | -3.75 | -810.00 | -13.47 | +14.93 |
| LARGE | S3 | B2 | -4.86 | -810.00 | +5.17 | -9.27 |

Relative changes computed as (mean W1 / mean baseline − 1) × 100%, rather than averaging per-seed percentages:

| Scale | KPI1 vs B1 | KPI1 vs B2 | KPI2 vs B1 | KPI2 vs B2 | KPI1b_final vs B2 |
|---|---:|---:|---:|---:|---:|
| SMALL | -7.38% | -6.93% | -83.93% | -83.12% | +14.63% |
| MEDIUM | -5.30% | -4.79% | -77.99% | -75.38% | +17.87% |
| LARGE | -5.17% | -4.26% | -81.91% | -74.59% | +12.78% |

## Relocation cap and simulation runtime

The cap can censor KPI2; fewer completed moves do not imply a corresponding reduction in uncapped relocation demand. Counts below are checkpoints that reached the configured cap, summed over nine runs per strategy.

| Scale | Strategy | Capped checkpoints / total | Mean elapsed time (s/run) |
|---|---|---:|---:|
| SMALL | B1 | 16 / 18 | 0.04 |
| SMALL | B2 | 9 / 18 | 0.03 |
| SMALL | W1 | 0 / 18 | 0.03 |
| MEDIUM | B1 | 86 / 90 | 0.45 |
| MEDIUM | B2 | 68 / 90 | 0.37 |
| MEDIUM | W1 | 14 / 90 | 0.46 |
| LARGE | B1 | 897 / 900 | 585.03 |
| LARGE | B2 | 517 / 900 | 273.76 |
| LARGE | W1 | 125 / 900 | 596.93 |

The elapsed values are recorded simulation times from the source CSVs, not API latency, warehouse operational throughput or a controlled hardware scaling benchmark. The historical seed 401 and later runs were recorded at different times; machine/load equivalence for all source runs has not been established. Do not infer formal runtime complexity from these figures.

## Interpretation and limitations

- W1 has lower mean KPI1 and KPI2 than both baselines at all three scales. At LARGE, KPI1 falls by 5.17% versus B1 and 4.26% versus B2; completed relocations fall by 81.91% and 74.59%, respectively. W1 wins on both metrics in all nine LARGE paired datasets. The observed normalized relocation rate is 1.50, 2.14 and 1.80 moves per 100 arrivals at SMALL, MEDIUM and LARGE: raw relocation counts alone would be misleading.
- The LARGE average relocation distance is approximately 5,031 m for W1, versus 35,107 m for B1 and 17,696 m for B2. The reduction is conditional on the common relocation policy and cap. B1 hits the cap at 897 of 900 LARGE checkpoints, B2 at 517, W1 at 125.
- KPI1b_final remains lower for B2 than W1 at all three scales and in each matched dataset; the LARGE mean for W1 is 12.78% higher than for B2. The weighted strategy does not dominate on modeled destination/picking distance.
- LARGE SI1 for W1 is 48.59% overall, below B1 (78.63%) and B2 (71.86%). In S3 W1 improves over B1 (55.25% vs 40.32%) but trails B2 (64.52%). This is a trade-off, not evidence of superior FEFO execution. No changes were made to the weights to improve a post-hoc metric.
- KPI3 at a given scale is unchanged across strategies because all arrivals are accepted and the simulation has no departures. Zero hard-constraint violations and full acceptance support correctness within the evaluated scenarios, not a guarantee of production correctness.
- The scale check is exploratory (three seeds per scenario); no formal significance or equivalence claim is made. Synthetic arrivals, fixed geometry, approximate Manhattan distances, no physical picking, the cap, and no controlled timing benchmark limit external validity. The original BA result remains **Partially achieved**; completing LARGE does not modify the primary validation or its outcome criteria.

## Reproduction and evidence integrity

Use the historical experiment source commit above and the Java source launcher, after compiling the backend and building its Maven classpath as described in the [exploratory follow-up](exploratory-follow-up.md). Invoke `Stage5Diagnostics.java SCALE LARGE 401` (or any individual seed 401–409); each command emits a header and three rows. Preserve the original seed 401 rather than rerunning it when assembling the reported dataset. The raw CSV is the source of truth; derived CSVs are descriptive summaries, not additional simulation runs.

SHA-256 of the supplied complete LARGE CSV (exact bytes, including PowerShell UTF-8 BOM and line endings):

`b5c7db79863f8d2573ac6f57bcfae129b99f513a27e36748687cf9a737316637`

SHA-256 of the historical input copies used in this analysis (line endings may differ in a Windows checkout):

| Source | SHA-256 |
|---|---|
| scale-large-partial.csv | `7c73db5dfc84ac0c4f16c0825a2864b6414a9c88b3c98a10bbb9026460bb5d00` |
| scale-small.csv | `263e44c12fa575e0ffe85de5219bf5e5b7913dbe3a17a7a5e526575707f15b67` |
| relocation-limit-sensitivity.csv | `39227f5cc96750ffe33405539fb371bbf902891eddf90f28e4009ddf03fe8f9e` |

SHA-256 of the supplied terminal transcript: `ef6c2a78185e1e57a9faefe1170870d1de38413ba66906d60cde5b0c5a328fba`.

For the explanatory note, update the existing scale-check results and the limitation that LARGE was incomplete; include the comparison and trade-offs above. Do not replace the primary MEDIUM validation tables with the follow-up subset. No changes to application code or the mathematical model are needed.
