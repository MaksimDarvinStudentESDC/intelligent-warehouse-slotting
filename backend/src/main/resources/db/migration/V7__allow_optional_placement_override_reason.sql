SET ROLE warehouse_owner;

ALTER TABLE stock_movements
    DROP CONSTRAINT chk_movements_override_reason,
    ADD CONSTRAINT chk_movements_override_reason CHECK (
        NOT is_override OR override_reason IS NULL OR length(btrim(override_reason)) > 0
    );

COMMENT ON COLUMN stock_movements.override_reason IS 'Optional reason supplied when choosing a location other than the first-ranked recommendation';

RESET ROLE;
