# Extended recommendation benchmark · 16 December 2026

**NFR1 passed twice at 1,000 locations. NFR9 remains under review.** This supplement extends the original 50–1,000 location experiment. One serial client requested Top 5 recommendations with one occupied location. C1 has no compatibility group, C2 is compatible and C3 is incompatible. Each run covered three sizes, three strategies and three cases, with 15 warm-ups and 100 timed requests per series. All 5,400 measured responses returned HTTP 200 and OK.

Run A is f8c98b020cec. Run B is 34927d2cda64. Each pair below shows A / B in milliseconds. Each column reports the highest case percentile independently, without pooling samples.

| Strategy | P95 at 1,000 | P95 at 5,000 | P95 at 10,000 | P99 at 10,000 |
|---|---:|---:|---:|---:|
| nearest_feasible | 90.99 / 86.23 | 210.53 / 90.54 | 154.60 / 110.55 | 201.93 / 155.15 |
| pick_frequency | 51.20 / 66.16 | 98.32 / 87.96 | 129.24 / 99.96 | 184.32 / 169.86 |
| weighted_score | 69.62 / 65.95 | 88.78 / 149.74 | 134.21 / 166.67 | 177.37 / 254.84 |

## Interpretation

The 1,000 ms P95 limit applies at 1,000 locations only. Larger sizes are exploratory. At 10,000 locations weighted_score had a higher P95 than pick_frequency in all six paired observations. These timings do not measure placement quality.

For each case and strategy, divide adjacent P95 growth by location count growth. Only one of 36 ratios exceeded 1. In C3, weighted_score rose from 59.67 to 134.21 ms in A (ratio 1.1245), and from 149.74 to 166.67 ms in B (0.5565). The higher starting latency in B explains the lower ratio despite a slower endpoint. Two runs cannot establish the cause of variability or an asymptotic bound. With 100 observations P99 is the second slowest response.

SELECT counts per request stayed fixed across sizes and runs. For C1 they were 4, 5 and 6 in table order. C2 and C3 each added one. Both runs recorded scans of compat_conflicts_pkey, users_pkey and product_classes_product_id_idx at every size. All reported locations indexes had zero scan deltas. Counters include warm-ups and cannot establish the query plan. Inspect EXPLAIN (ANALYZE, BUFFERS) for candidate selection before changing indexes. Test higher occupancy and concurrency separately.

## Verification

Run `python verify.py` from this folder with Python 3 and assertions enabled. It reads both original ZIPs, checks series coverage, iterations, statuses, nearest-rank P95/P99 and maxima against summary.csv, checks SELECT stability and rebuilds comparison.csv. Blank growth values indicate the initial size. The original archives retain reports, index deltas, SVG charts and raw timings.
