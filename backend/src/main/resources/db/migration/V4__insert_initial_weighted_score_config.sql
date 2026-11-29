-- Initial weighted score configuration.
-- Preserves the existing recommendation algorithm parameters.
-- These values are provisional and have not been tuned experimentally.

SET ROLE warehouse_owner;

INSERT INTO strategy_configs (
    name,
    version,
    strategy_code,
    w_class,
    w_distance,
    w_shelf_life,
    w_density,
    low_shelf_life_days,
    top_n,
    is_default,
    frozen_at
)
VALUES (
           'Optimized - Weighted Score',
           1,
           'weighted_score',
           0.2500,
           0.3500,
           0.2500,
           0.1500,
           30,
           5,
           TRUE,
           NULL
       );