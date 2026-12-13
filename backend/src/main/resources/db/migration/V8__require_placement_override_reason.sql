SET ROLE warehouse_owner;

-- Preserve movements recorded without a reason while V7 was in force.
-- PostgreSQL checks this constraint for new writes without scanning existing rows.
ALTER TABLE stock_movements
    DROP CONSTRAINT chk_movements_override_reason,
    ADD CONSTRAINT chk_movements_override_reason CHECK (
        NOT is_override OR (override_reason IS NOT NULL AND override_reason ~ '[^[:space:]]')
    ) NOT VALID;

COMMENT ON COLUMN stock_movements.override_reason IS 'Required for new placements outside the first-ranked recommendation (US5.4)';

RESET ROLE;
