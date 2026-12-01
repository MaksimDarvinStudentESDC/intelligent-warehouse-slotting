# Recommendation performance — Stage 7

Local sequential HTTP measurements, 1,000 locations, 100 measured requests per strategy/scenario, Top N 5. C1: no compatibility groups; C2: compatible groups; C3: incompatible groups. Values below are transcribed from the preserved CSV evidence (decimal commas in original files).

| Evidence | Strategy | Success | Errors | Validation errors | Feasible | P95 (ms) | Result |
|---|---|---:|---:|---:|---:|---:|---|
| C1-after.csv | nearest_feasible | 100 | 0 | 0 | 995 | 48.48 | PASS |
| C1-after.csv | pick_frequency | 100 | 0 | 0 | 995 | 52.15 | PASS |
| C1-after.csv | weighted_score | 100 | 0 | 0 | 995 | 37.65 | PASS |
| C2-after.csv | nearest_feasible | 100 | 0 | 0 | 995 | 47.84 | PASS |
| C2-after.csv | pick_frequency | 100 | 0 | 0 | 995 | 48.82 | PASS |
| C2-after.csv | weighted_score | 100 | 0 | 0 | 995 | 39.73 | PASS |
| C3-after.csv | nearest_feasible | 100 | 0 | 0 | 992 | 112.03 | PASS |
| C3-after.csv | pick_frequency | 100 | 0 | 0 | 992 | 125.42 | PASS |
| C3-after.csv | weighted_score | 100 | 0 | 0 | 992 | 131.6 | PASS |
| C3-before.csv | nearest_feasible | 100 | 0 | 0 | 992 | 2594.02 | FAIL |
| C3-before.csv | pick_frequency | 100 | 0 | 0 | 992 | 1368.83 | FAIL |
| C3-before.csv | weighted_score | 100 | 0 | 0 | 992 | 1394.23 | FAIL |

After optimization all 900 measured requests succeeded with no validation errors. Worst observed P95 was 131.60 ms. C3 P95 improved by approximately 23.15x, 10.91x and 10.59x for B1, B2 and weighted respectively. The 1-second threshold passed for this dataset, not necessarily the largest final experiment or concurrent traffic. Measurements precede the final Top N patch; regression tests were subsequently reported passing, but no new latency measurement is claimed. Hardware and full environment metadata are not recorded here. No KPI superiority or concurrent placement safety is established.

## Evidence

- [C1-after.csv](evidence/C1-after.csv)
- [C2-after.csv](evidence/C2-after.csv)
- [C3-after.csv](evidence/C3-after.csv)
- [C3-before.csv](evidence/C3-before.csv)
