SET ROLE warehouse_owner;

-- Keep the previous profile and its historical references. Switch the default atomically.
UPDATE strategy_configs
SET is_default = FALSE
WHERE is_default;

INSERT INTO strategy_configs (
    name, version, strategy_code, w_distance, w_class, w_shelf_life, w_density,
    low_shelf_life_days, top_n, is_default, frozen_at
)
VALUES (
    'Stage 5 - Frozen W1', 1, 'weighted_score', 0.5000, 0.2000, 0.1500, 0.1500,
    30, 5, TRUE, CURRENT_TIMESTAMP
);

RESET ROLE;
