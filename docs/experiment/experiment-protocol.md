# Experiment Protocol

**Project:** Intelligent Warehouse Slotting Optimization System  
**Version:** 1.0 — Design Baseline  
**Status:** Stage 1 design completed; implementation and empirical validation pending  
**Date:** 2026-12-05

## 1. Purpose and requirements

Evaluate whether multi-criteria warehouse putaway improves movement distance and additional movements relative to two baselines, without compromising feasibility or capacity utilization. This is a synthetic, controlled simulation, not evidence from a real warehouse pilot.

Normative source: `BA_Maksim_Darvin.pdf`, Section 2.1, pp. 12–14; Sections 2.3–2.4; Section 2.7; Table 2.15, p. 24; Appendix A, US6.1–US6.5, pp. 29–30. BA requirements take precedence over proposed implementation details below. Numeric generator settings and tuning rules are design choices, not guaranteed improvements.

### 1.1 Requirements traceability

| Requirement | Design response | Verification |
|---|---|---|
| US6.1 (Must) | Shared immutable scenario, independent state, fixed seeds and parameters, frozen configuration | Dataset equality, repeatability, persistence tests |
| US6.2 (Must) | Fixed KPI formulas and differences against both baselines | Manual reference cases |
| US6.3 (Must) | Side-by-side mean ± SD, deterioration highlighting, outcome level | Aggregation and UI tests |
| US6.4 (Could) | CSV/PDF report including parameters, seed and metrics | Deferred export tests |
| US6.5 (Must) | Shared checkpoint relocation policy, one log entry per move | Relocation and conservation tests |
| BG1 | KPI1, KPI2 | Comparative evaluation |
| BG2 | KPI3, KPI4 | Utilization and constraint audit |
| BG3 | SI1, KPI4 | Shelf-life accessibility and constraint audit |
| BG4 | SI2, SI3 | Explanation completeness and usability |

## 2. Strategies and fair comparison

- B1 (`nearest_feasible`): choose the feasible location nearest receiving; break ties by stable location ID.
- B2 (`pick_frequency`): use ABC demand classes, directing A to FAST, B to MIDDLE, C to REMAINING for the product's outbound destination. Within the target tier choose the nearest destination distance, then ID. If unavailable, choose the nearest feasible location outside it. Missing classification follows the existing strategy fallback. No XYZ, shelf-life, density or tuned weights.
- Optimized (`weighted_score`): reuse the existing weighted ranking, combining normalized destination distance D, ABC/XYZ affinity C, shelf-life accessibility E and volume fit U. Score = wD·D + wC·C + wE·E + wU·U. Preserve the existing calculator and deterministic tie-breaking; record implementation version.

All strategies receive the same initial state, arrival sequence, demand events, evaluated location set, feasibility rules and relocation policy. Feasible sets are identical for identical state and batch inputs; they may diverge after different placement decisions. Select rank 1 automatically, with Top N = 5. No operator overrides in simulation. Baselines are not tuned.

## 3. Metrics and success indicators

Let P be successful incoming putaways, R completed relocations, L the fixed set of active and technically available putaway locations, and t a checkpoint or final observation.

| Metric | Definition | Desired direction |
|---|---|---|
| KPI1 (m) | sum over P of (receiving-to-location distance + location-to-product-destination distance) / count(P) | Lower than both baselines |
| KPI2 (moves) | count(R), including repeated moves of a batch as separate operations | Lower than both |
| KPI3 (%) | 100 × occupied batch volume in L at t / sum of usable volume capacity in L | Higher in S2, without increased rejections |
| KPI4 (violations) | Count hard-constraint violations among returned recommendations and executed placements, including relocation targets | Zero for every strategy |
| SI1 (%) | 100 × number of placed short-shelf-life batches in their destination FAST tier / number of placed short-shelf-life batches | Higher than both |
| SI2 (%) | 100 × recommendation responses with ranked list and explanation / recommendation responses requiring a ranked list | 100% |
| SI3 (%) | 100 × participants correctly interpreting explanations / participants assessed (or equivalent expert-checklist ratio) | Clear majority |

KPI1 measures original putaways, not relocation distances or initial stock. KPI3 includes initial stock and accepted incoming volume, excludes unavailable locations, and is measured at checkpoints and the end. With no departures and identical accepted volume it cannot distinguish strategies. Report rejected batch count, rejected volume, accepted count and runtime alongside KPIs. KPI4 is a correctness control, not an optimization benefit. Ordinary infeasibility correctly rejected is not a violation. Define violation counting granularity before tuning (proposed: one violating recommendation or placement event, with individual reasons recorded). Audit all returned recommendations, not only rank 1.

SI1 is proposed as an end-state measure over all stored batches, evaluated at the observation date; unknown expiry is excluded. Report denominator and short-life rejection counts to expose selection effects. SI2 treats legitimate empty results separately, with explicit no-feasible-location explanations; verify response-level coverage as well. SI3 requires a separate usability assessment, not synthetic simulation. These denominator conventions are design interpretations of BA and must be fixed before runs.

Zero denominators produce N/A, not zero. Example: two successful putaways with combined distances 30 and 44 m yield KPI1 = 37 m; two recorded relocations yield KPI2 = 2; 600 dm³ occupied out of 1,000 dm³ yields KPI3 = 60%.

## 4. Scenario protocol and datasets

| Parameter | S1 ordinary | S2 high utilization | S3 short shelf life |
|---|---:|---:|---:|
| Initial utilization | 20% | 50% | 20% |
| Incoming volume / total capacity | 50% | 45% | 50% |
| Potential final utilization | 70% | 95% | 70% |
| Short-life arrivals | 10% | 10% | 40% |

These are target volume loads, not actual achieved occupancy. All metrics are calculated in all scenarios; KPI3 is principally evaluated in S2 and SI1 in S3.

| Scale | Locations | SKUs | Target arrivals | Purpose |
|---|---:|---:|---:|---|
| Micro | 5 | 5 | 10 | Manual/unit tests |
| Small | 50 | 100 | 200 | Integration |
| Medium | 200 | 500 | 1,000 | Main comparison |
| Large | 1,000 | 5,000 | 10,000 | Scalability |

Arrival counts are approximate; reconcile batch sizes and counts with target total incoming volume and record realized parameters. Use 90 days of initial demand history and a seven-day simulation horizon. Fix a start date before generation. No system-clock dependency in simulation.

### 4.1 Warehouse generation

Generate active STORAGE locations with capacity 500–2,000 dm³, maximum weight 200–1,000 kg, maximum dimensions L 800–1,600 mm, W 600–1,200 mm, H 500–1,800 mm. Target distances 5–100 m, derived from a consistent coordinate layout using Manhattan distance |x1−x2| + |y1−y2|. This approximates geometry, not aisle routing. Validate physical consistency of generated capacities and dimensions.

Assign destination-specific access tiers FAST/MIDDLE/REMAINING to approximately 20/30/50% of locations by distance with stable ID tie-breaks. Freeze boundaries before first run. PICKING and SHIPPING may have different tiers. Reconcile location-level targets with the existing zone-level schema in Stage 2.

### 4.2 Product catalog and arrivals

Generate stable SKU codes (`SIM-SKU-000001`), synthetic names, dimensions L 50–600 mm, W/H 50–400 mm, unit weight 0.1–20 kg, outbound flow PICKING or SHIPPING, optional compatibility group and expiry applicability. Unit volume = L×W×H / 1,000,000 dm³; batch volume and weight = unit values × positive integer quantity. Validate precision and ranges against existing domain rules.

Arrival fields: stable arrivalSeq, productId, batchCode, quantity, totalVolume, totalWeight, arrivalDate, expiryDate. Dates are nondecreasing by sequence. Target batch mix: 50% small (10–100 dm³), 35% medium (100–300), 15% large (300–800). Integer quantities may cause deviations; record realized distribution. Do not tailor inputs to a particular strategy.

| Remaining shelf life at arrival | S1/S2 | S3 |
|---|---:|---:|
| Unknown / not applicable | 30% | 10% |
| 91–365 days | 40% | 25% |
| 31–90 days | 20% | 25% |
| 8–29 days | 10% | 40% |

Use a fixed 30-day low-shelf-life threshold (strictly below 30). The generation categories do not change with tuning. Minimum eight days prevents expiration during the seven-day main simulation; apply a corresponding rule to initial stock. Test expired, same-day, one-day and threshold-boundary batches separately.

### 4.3 Demand history

Generate heterogeneous pick-frequency history; do not directly assign ABC/XYZ labels. Target approximately 20/30/50% of SKUs contributing 80/15/5% of demand. Reuse cumulative-share ABC calculation and existing XYZ CV thresholds. Target CV profiles: X 0–0.3, Y 0.6–0.9, Z 1.2–2.5. Actual classes are computed, not guaranteed. Include zero-demand days and test missing history. Generate common future demand events independently of strategy decisions; no future information is used at a checkpoint.

### 4.4 Compatibility and initial state

Synthetic groups: GENERAL, FOOD, CHEMICAL, COSMETICS, ELECTRONICS. Example symmetric conflicts: CHEMICAL–FOOD and CHEMICAL–COSMETICS; other pairs allowed. This is a synthetic test matrix, not regulatory advice. Generate initial stock by a neutral deterministic feasible placement procedure, not one of the compared strategies. Validate initial occupancy, weight, dimensions and compatibility. Store actual initial placement, not only aggregate occupancy.

### 4.5 Reproducibility

Use `java.util.Random` with explicit seed, stable iteration order and deterministic IDs. Persist generatorVersion, protocolVersion, seed, scenario type, realized generator parameters, evaluationStartDate, classification window, arrival sequence, initial stock, product/location/zone data, compatibility rules, demand history/events, strategy configuration and implementation version. Store a canonical dataset hash (proposed SHA-256 over stable serialized data); define serialization and numeric precision before implementation. Seed alone is insufficient. Independent mutable state copies must never modify the snapshot or live warehouse.

## 5. Tuning and validation

Tuning seeds: S1 1–5, S2 6–10, S3 11–15; validation seeds: S1 101–110, S2 111–120, S3 121–130. Both sets include S1–S3 with identical generator settings. Scenario identifiers: `TUNING-S1-001`, `VALIDATION-S1-101`, etc.

| Candidate | Distance | ABC/XYZ | Shelf life | Volume fit |
|---|---:|---:|---:|---:|
| W0 default | .35 | .25 | .25 | .15 |
| W1 | .50 | .20 | .15 | .15 |
| W2 | .25 | .45 | .15 | .15 |
| W3 | .25 | .20 | .40 | .15 |
| W4 | .25 | .20 | .15 | .40 |
| W5 | .25 | .25 | .25 | .25 |
| W6 | .40 | .35 | .15 | .10 |
| W7 | .30 | .15 | .25 | .30 |

All weights are nonnegative and sum to one. This finite search does not guarantee global optimality. Keep ABC/XYZ rules, tier boundaries, Top N, shelf-life threshold and relocation parameters common and fixed. Any preliminary calibration of common parameters must use tuning data only and requires rerunning all affected comparisons before freeze.

Selection: exclude invalid candidates (KPI4 > 0), require no increase in rejection count against either baseline and no S2 utilization deterioration. Proposed guardrails compare means within each scenario type. Minimize L = 0.5 × mean(KPI1_W)/max(mean(KPI1_B1), 1 m) + 0.5 × mean(KPI2_W)/max(mean(KPI2_B1), 1 move), with equal scenario-type representation. Tie-break by higher S2 KPI3, higher S3 SI1, then candidate ID. Missing primary metrics make a candidate ineligible for automatic selection; do not silently substitute zero. If no candidate meets guardrails, retain W0 only if valid and explicitly report fallback and failed guardrails; if W0 is invalid, stop and investigate. Invalid baselines also block valid comparison.

Tuning: 15 scenarios × (2 baselines + 8 candidates) = 150 runs. Validation: 30 scenarios × 3 strategies = 90 runs. Total planned main runs = 240, excluding calibration, regression, repeatability and scalability tests.

Freeze selected weights, thresholds, classification rules, tier boundaries, generator settings, seed sets, relocation rules, metric formulas, selection and aggregation rules, implementation version and protocol hash before validation. Record the frozen artifact with results. If a change is needed after validation inspection, version the protocol, repeat tuning and use fresh unseen validation seeds.

## 6. Simulation rules

1. Load and validate immutable scenario and frozen configuration; create independent mutable state.
2. Compute initial ABC/XYZ using the 90-day history.
3. For each arrival in sequence, set evaluation date, validate input, filter current feasible locations, rank using shared strategy, audit returned recommendations and automatically select rank 1.
4. If feasible, atomically update occupancy and batch location, recording PUTAWAY. Otherwise record REJECTION and leave state unchanged. No retry or batch splitting. Invalid input or implementation defect is distinct from ordinary lack of capacity.
5. Every 100 processed arrivals (including rejections), update classification, perform common relocation policy and record checkpoint metrics.
6. Perform final checkpoint if not already executed at the last arrival; validate state, calculate metrics and persist results.

Use a rolling 90-day history ending at the current simulation observation; consume only demand events available at that point. Define deterministic ordering of same-date demand and arrival events before implementation. Classification is held between checkpoints. Demand events do not reduce stock: no outbound fulfillment, disposal or full FEFO picking simulation.

### 6.1 Shared constraints

Check warehouse scope, active status, free volume, free weight, dimensions and compatibility using common rules. Apply shared expiry eligibility checks. Simulation compatibility uses its own placed batches, never live DB contents. Audit recommendations and actual placement targets independently. Preserve existing live bulk compatibility optimization.

### 6.2 Relocation policy

At each checkpoint, a placed batch is eligible if (ABC class A OR known remaining shelf life < 30 days), its current location is outside the FAST tier for its outbound destination, and a feasible FAST target exists. Use the same rule for all strategies. Sort short-life batches first by ascending remaining days, then other A batches, then stable batch ID. Recheck eligibility and feasibility immediately before moving. Select nearest feasible FAST target by destination distance, then stable ID. Maximum ten completed relocations per checkpoint. No swaps, forced moves or splitting. A final checkpoint coinciding with a regular checkpoint runs only once.

Atomically release source occupancy, occupy target and update batch location and compatibility indexes. Preserve total volume and weight. Record one RELOCATION per completed move, even if both eligibility conditions hold; repeated moves count separately. Do not revise original putaway KPI1. No target means no move. Record checkpoint candidate counts and cap saturation for calibration; a cap may mask differences in KPI2.

### 6.3 Operation log and validation

Logical log fields: operationSequence, operationType (PUTAWAY/REJECTION/RELOCATION), simulationDate, batchId, sourceLocationId, targetLocationId, receivingDistance, destinationDistance, batchVolume, batchWeight, reason. Record checkpoint identity where applicable. Log must support replay and independent metric calculation. Persist invalid recommendation/placement diagnostics separately or as typed events; exact schema pending Stage 2.

Final invariants: no negative occupancy, capacity/weight overflow, dimension or compatibility violation, duplicate placement, missing arrivals or unrecorded relocations. Incoming count = accepted + rejected; final volume = initial volume + accepted volume (likewise weight). Verify occupancy against batch contents. A technical failure is FAILED; a constraint violation invalidates the run. Neither may be silently dropped from reports.

## 7. Architecture

Retain Java/Spring Boot modular monolith, PostgreSQL and React/TypeScript. Separate live and simulation state adapters while sharing ranking, classification and constraint evaluation. Resolve date, product classification and frozen weights before ranking; avoid live repository reads inside simulation strategies. Reuse `RankingStrategy`, `WeightedScoreCalculator`, `ClassificationCalculator`; adapt `EvaluationContext`, `PickFrequencyStrategy`, `WeightedScoreStrategy`, `HardConstraintsService`. Keep transactional `PlacementService` for live mode only. Preserve existing API behavior and performance.

Proposed package `com.warehouse.slotting.experiment`:

| Package | Candidate components |
|---|---|
| domain | ExperimentProtocol, ScenarioDefinition, WarehouseSnapshot, SimulationState, SimulationLocationState, SimulationBatchState, SimulationOperation, SimulationResult, ExperimentValidity, ExperimentOutcome |
| generation | ScenarioGenerator, WarehouseGenerator, ProductCatalogGenerator, DemandHistoryGenerator, ArrivalSequenceGenerator, InitialStateGenerator, DatasetHasher |
| simulation | SimulationEngine, SimulationPlacementService, SimulationContextFactory, SimulationClassificationService, RelocationPolicy, RelocationService, SimulationValidator |
| metrics | KpiCalculator, SuccessIndicatorCalculator, StatisticalAggregator |
| comparison | StrategyComparisonService, ExperimentOutcomeEvaluator, WeightTuningService |
| service | ExperimentOrchestrator |
| repository/controller/dto | Persistence, experiment API and transport contracts |

Names and decomposition are provisional; do not create unnecessary abstractions. Decide entity versus independent domain-record interfaces during shared-context implementation.

Use maps keyed by stable location and batch IDs, location-to-batch sets, per-location compatibility-group counts, conflict adjacency sets, classification map and ordered arrival/operation lists. Maintain group counts during relocation. Expected filtering O(L×G), sorting O(L log L), candidate relocation sorting O(B log B); map updates average O(1). These are theoretical estimates, not measured performance.

### 7.1 Persistence and execution

Audit existing `experiments`, `scenarios`, `sim_runs`, `sim_operations`, `sim_run_metrics` tables before migrations. Verify snapshots, multiple configurations, repeated runs, checkpoint metrics, ordered operations, frozen parameters, hashes and failure diagnostics. No schema change is approved by this document alone.

Transaction 1 creates run and loads all required data; compute outside a long-running DB transaction; transaction 2 atomically persists operations, metrics and completion. On persistence failure roll back and record FAILED in a separate transaction. Avoid lazy-loading dependencies. Execution status (PENDING/RUNNING/COMPLETED/FAILED), validity (NOT_EVALUATED/VALID/INVALID) and comparative outcome (ACHIEVED/PARTIALLY_ACHIEVED/NOT_ACHIEVED) are separate concepts. Outcome applies to comparison, not individual runs.

Use bounded Spring TaskExecutor for background execution and progress API (NFR2 Should); start with sequential runs, no external queue or distributed cluster. Report completed/failed runs, current phase and elapsed time. Define restart/recovery behavior during implementation.

## 8. Statistical analysis and outcome

Report validation-only results per scenario type and strategy: arithmetic mean = sum(x)/n; sample SD = sqrt(sum((x−mean)^2)/(n−1)). SD is N/A for n < 2. Preserve per-seed observations and valid observation counts. Report absolute differences Optimized − B1 and Optimized − B2; optionally relative differences when baseline is nonzero. Pair by scenario and seed. Lower KPI1/KPI2 and higher KPI3/SI1 are favorable. Highlight every deterioration. Tuning results are separate reference material. Report runtime and limitations. No claim of statistical significance from mean ± SD alone.

BA Table 2.15 distinguishes development success, experiment validity and research outcome. Achieved: KPI1–KPI3 improve against both baselines in their expected directions, KPI4 = 0 for all and no metric worse than either baseline. Partially achieved: at least one of KPI1–KPI3 improves over B1 and KPI4 = 0 for all; disclose trade-offs including failure to beat B2. Not achieved: other cases, with reasons. KPI3 is auxiliary and primarily interpreted in S2. Invalid or incomplete comparisons cannot substantiate a valid optimization claim. Exact cross-scenario outcome aggregation and numerical tie tolerance must be fixed before tuning; do not weaken BA criteria after results are seen. SI1, SI3, runtime and Should-story coverage are accompanying results. Development success also requires all 22 Must stories, the end-to-end demonstration and all Must NFRs.

## 9. Verification plan

| ID | Test | Expected |
|---|---|---|
| EXP-T01–04 | Same/different seeds, common initial state, independent copies | Deterministic generation and isolation |
| EXP-T05–07 | No feasible target, valid placement, incompatibility | Rejection logged; occupancy correct; conflict excluded |
| EXP-T08–14 | A/short-life eligibility, both conditions, no FAST target, cap, conservation, final checkpoint | Common rule; one count per move; no duplicate checkpoint |
| EXP-T15–18 | Manual KPI1–4 examples | Reference values; invalid recommendation detected |
| EXP-T19–20 | Repeat run, live default mutation | Identical metrics; frozen context unaffected |
| EXP-T21–23 | Overlapping seeds, validation before freeze, tuning contamination | Reject invalid protocol; validation-only aggregation |
| EXP-T24–26 | Worse than B2, live isolation, persistence failure | Highlight deterioration; live state unchanged; rollback |
| EXP-T27–29 | Empty KPI1/SI1 denominator, no valid candidate | N/A; explicit fallback or stop |
| EXP-T30 | Large dataset | Runtime and scaling recorded |

Add live/simulation parity tests for all ranking and constraint rules, classification isolation, boundary expiry, deterministic ties, log replay, exact volume/weight conservation and operational regression tests.

| NFR | Verification |
|---|---|
| NFR1 | Recommendation p95 ≤ 1 s at largest experimental scale |
| NFR2 | Background progress for runs >10 s; runtime report |
| NFR3 | Input validation, security and injection/XSS tests |
| NFR4 | Authentication and HTTPS outside local environment |
| NFR6 | Explanation usability and SI3 assessment |
| NFR7 | Real PostgreSQL concurrent placement and rollback tests; simulation isolation is not sufficient |
| NFR8 | Repeated same-data/parameter/seed runs yield identical metrics |
| NFR9 | Indexed queries and scaling tests at multiple sizes |
| NFR10 | Coverage ≥70%, complete public OpenAPI |
| NFR11 | Docker Compose startup without manual data setup |

Other BA NFRs remain applicable at system level; this table focuses on experiment-related verification.

## 10. Scope, risks and open decisions

In scope: synthetic scenarios, shared strategies and constraints, isolated putaway/relocation simulation, classification updates, metrics, tuning, statistical comparison and dashboard. Optional export remains Could. Out of scope: real WMS integration, full outbound/FEFO picking, route optimization, worker simulation, write-offs, batch splitting, swaps, distributed execution and advanced weight-search algorithms.

Limitations: synthetic demand and approximate distances do not establish real-world effectiveness; no physical depletion; KPI3 depends on accepted volume; relocation cap can censor KPI2; tuning is a finite search. Report realized distributions and any trade-offs.

| Gap | Resolution |
|---|---|
| EXP-G01–04 | Stage 2: schema support for configurations, snapshots, checkpoints, frozen artifacts |
| EXP-G05–06 | Stage 3: reconcile volume/count targets and stable IDs |
| EXP-G07 | Stage 4: shared context and regression-safe strategy adaptation |
| EXP-G08–09 | Stages 7–9: missing metrics, outcome aggregation, invalid-run handling |
| EXP-G10 | Before freeze: calibrate S2 load and relocation-cap saturation using tuning data only |

Before first tuning comparison, resolve metric counting/denominator conventions, observation dates, event ordering, numeric precision, generator distributions and aggregation rules. Record any common-rule calibration in a new protocol revision. No validation results may influence these choices.

## 11. Roadmap and status

1. Requirements & Experiment Design — design completed (1.1–1.10).
2. Database & Domain Model Verification — next.
3. Dataset & Scenario Generation.
4. Reproducible Evaluation Context.
5. Simulation Engine.
6. Relocation Simulation.
7. KPI & Success Indicators Calculation.
8. Experiment Orchestration.
9. Comparative & Statistical Analysis.
10. Experiment REST API.
11. Frontend Experiment Dashboard.
12. Experimental Testing & Validation.
13. Final Verification & Documentation.

This document records design decisions, not implemented functionality or measured experimental results. No code, migrations or live data are modified by this specification. Freeze a separate final protocol revision after tuning and before validation.

### Calibration revision 1.1 (before tuning)
Generator 1.1 uses volume-dependent unit weight (nominal density 0.08–0.30 kg/dm³, rounded and bounded to 0.1–20 kg), retries initial product selection, and scales relative arrival size categories (55/200/550 with jitter) to the scenario total volume. Absolute batch-size bands above are superseded by relative categories because fixed counts and capacity targets can conflict, particularly at LARGE scale. Integer quantities and physical limits may cause deviations. Actual initial utilization, incoming volume ratio and short-life arrival ratio are saved in existing generator_params JSON. Empty-location feasibility does not guarantee placement in occupied state. Earlier 1.0 smoke results are not comparable with 1.1. This revision is provisional until calibration and acceptance tests finish.

### Amendment 1.2 (before tuning)
Daily demand totals are split into positive pick events (approximately one event per ten units, at least one for positive demand). ABC counts events; XYZ sums units per day, including implicit zero days. Dataset hashes change. Independent state and operation-accounting audits run at initialization and each checkpoint; violations invalidate the run. Comparison requires exactly 90 validation observations, a common start date and scale, and known strategies. Earlier 1.0/1.1 experiments are smoke tests only.
