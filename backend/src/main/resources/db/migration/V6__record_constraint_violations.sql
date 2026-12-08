SET ROLE warehouse_owner;

-- Snapshot identifiers and labels so the report remains readable after catalog edits.
CREATE TABLE constraint_violations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    warehouse_id bigint NOT NULL,
    batch_id bigint NOT NULL,
    batch_code text NOT NULL,
    location_id bigint NOT NULL,
    location_code text NOT NULL,
    category text NOT NULL,
    reason text NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX constraint_violations_warehouse_period
    ON constraint_violations (warehouse_id, occurred_at DESC, id DESC);
CREATE INDEX constraint_violations_warehouse_category_period
    ON constraint_violations (warehouse_id, category, occurred_at DESC, id DESC);

RESET ROLE;
