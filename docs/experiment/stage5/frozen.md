# Stage 5 validation freeze

- Evaluation start: 2026-12-06. Scale: MEDIUM (200 locations, 500 SKUs, 1,000 arrivals per scenario).
- Generator 1.2. Protocol 1.2 with this freeze amendment. Implementation label: stage5-2026-12-06.
- Tuning seeds: S1 1–5, S2 6–10, S3 11–15. Validation seeds: S1 101–110, S2 111–120, S3 121–130.
- Candidate W1 selected on tuning seeds using the guardrails and loss in protocol section 5. Weights (distance, class, shelf life, volume fit): 0.50, 0.20, 0.15, 0.15.
- Top N = 5, 90-day history, seven-day horizon, checkpoint every 100 arrivals, maximum 10 relocations per checkpoint, short shelf life strictly below 30 days, expiry score horizon 30 days. Classification and generator rules remain as in version 1.2.
- Compute means and sample SD by scenario type for validation only, with ten seeds per strategy. Differences are optimized minus baseline. Use 1e-9 absolute tolerance on stored means for outcome decisions. Compare KPI1 and KPI2 as primary in all types and KPI3 as primary in S2. KPI3 deterioration in other types, increased rejection count/volume, and lower SI1/SI2 are highlighted and prevent Achieved. Missing SI means incomplete indicator evidence, preventing Achieved; KPI4 and primary observations determine comparison validity. Runtime is descriptive.
- Any eligibility or optimization claim is restricted to this synthetic experiment. The separate SI3 assessment remains pending.
