# Stage 5 acceptance · US6.1 and US6.3

**Research outcome: partially achieved.** In all three scenario types, the optimized strategy reduced mean putaway distance and completed relocations against both baselines. Final volume utilization was identical, at about 95% in S2. All strategies accepted every incoming batch and recorded zero hard-constraint violations. SI2 explanation coverage was 100%. SI3 was outside the original frozen simulation and was evaluated separately on 24 December 2026: 2/2 independent general users met the 4/5 threshold (100% SI3; 9/10 unassisted answers). See the [SI3 session](../../testing/evidence/SI3-session.md) for the small-sample and evidence limitations. The historical freeze and overall Partially achieved research outcome are unchanged.

## Validation results

Each cell is mean ± sample standard deviation from ten validation seeds. S1 is ordinary load, S2 high utilization, and S3 has more short-life arrivals. The complete statistics, including raw deltas, rejection counts and volumes, and runtime, are in `summary.csv`.

| Scenario | Metric | B1 Nearest feasible | B2 Pick frequency | W1 Weighted score |
|---|---|---:|---:|---:|
| S1 | KPI1 (m) | 86.82 ± 1.93 | 87.96 ± 3.16 | 82.97 ± 2.29 |
| S2 | KPI1 (m) | 93.24 ± 2.19 | 88.97 ± 2.60 | 86.99 ± 2.52 |
| S3 | KPI1 (m) | 87.03 ± 1.23 | 87.18 ± 2.76 | 82.94 ± 1.82 |
| S1 | KPI2 (moves) | 100.00 ± 0.00 | 81.00 ± 8.04 | 19.00 ± 4.03 |
| S2 | KPI2 (moves) | 91.20 ± 5.07 | 65.50 ± 12.43 | 22.70 ± 2.75 |
| S3 | KPI2 (moves) | 100.00 ± 0.00 | 100.00 ± 0.00 | 25.90 ± 3.70 |
| S2 | KPI3 (%) | 95.00 ± 0.01 | 95.00 ± 0.01 | 95.00 ± 0.01 |
| S1 | SI1 (%) | 98.74 ± 1.71 | 97.64 ± 3.60 | **62.41 ± 4.96** |
| S2 | SI1 (%) | 83.65 ± 7.55 | 70.73 ± 10.54 | **40.35 ± 6.59** |
| S3 | SI1 (%) | 39.75 ± 1.59 | 57.98 ± 3.42 | **57.68 ± 5.20** |

Bold indicates a regression against at least one baseline. SI1 fell by 36.32 and 35.23 percentage points against B1 and B2 respectively in S1, and by 43.29 and 30.38 points in S2. In S3 it rose 17.94 points over B1 and fell 0.30 points against B2. The comparison highlights each affected delta.

The generator uses synthetic arrivals and approximate distances. All strategies stored the same volume at the end, so final utilization tied. The checkpoint limit constrains observed relocations. In S3 both baselines averaged the maximum 100 relocations, so this metric measures completed moves under that policy. Results are descriptive and apply to the frozen configuration and dataset.

## Reproduce the experiment

From the repository root in PowerShell, with Java 25, Maven and Python on PATH:

```powershell
mvn -f backend/pom.xml -DskipTests compile dependency:build-classpath "-Dmdep.outputFile=target/stage5-classpath.txt"
if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }
$deps = (Get-Content .\backend\target\stage5-classpath.txt -Raw).Trim()
$cp = ".\backend\target\classes;$deps"
$d = '.\docs\experiment\stage5'
java -Xmx1g -cp $cp "$d\Stage5.java" TUNING | Set-Content -Encoding Ascii .\stage5-tuning.csv
python "$d\select.py" .\stage5-tuning.csv
java -Xmx1g -cp $cp "$d\Stage5.java" VALIDATION | Set-Content -Encoding Ascii .\stage5-validation.csv
python "$d\summarize.py" .\stage5-validation.csv
```

The runner uses the application generator, strategies, common constraints, simulation and metric calculator. One snapshot is shared as input for each seed. The pre-run dataset hash is verified after each strategy. The first seed of each validation scenario type is regenerated and rerun for all three strategies. The runner compares operations, final placements, checkpoints, violations and explanation counters, with elapsed time excluded.

For the application acceptance check, open **Compare strategies** (`/compare`) as a Planner or Manager. Select **MEDIUM**, **VALIDATION**, start date **2026-12-06**, implementation version `stage5-2026-12-06`. Give the experiment a name and run it. After **30 / 30 completed**, check **Saved protocol** for the selected weights and **Validation comparison** for the outcome and highlighted SI1 differences. Use the same settings for a repeat. The runtime varies by machine.

## Verification evidence

- Java 25 and isolated PostgreSQL 16.8. The REST validation request completed 30 of 30 scenarios with 90 valid strategy observations. The stored comparison returned `PARTIALLY_ACHIEVED` and five SI1 regression notes. All persisted KPI and SI values and counts matched the direct simulator within PostgreSQL metric precision. See `api-status.json` and `api-comparison.json`.
- All nine repeat runs matched on deterministic outputs. Tuning and validation seed sets were disjoint. Both sets of per-seed observations include dataset hashes.
- All 46 frontend tests and the production build passed. All 21 experiment unit test methods passed when invoked directly with the compiled test classes. The offline Maven cache lacked the Surefire JUnit provider, so this check used the compiled methods instead of Surefire. Full repository acceptance is a separate stage.
- The API TUNING mode remains available for a smoke run with W0. The official eight-candidate selection for this freeze is reproduced by the tuning runner above. Migration V9 activates the frozen W1 weights as the default for live warehouse recommendations. Validation still pins W1 explicitly for reproducibility.
