-- Refresh names on an already seeded local demo database. Run after Flyway.
BEGIN;
SET LOCAL search_path TO public;

-- Serialize with the main demo loader and verify the target before updating labels.
SELECT pg_advisory_xact_lock(20261120, 1);
DO $$
BEGIN
    IF (SELECT count(*) FROM warehouses WHERE name = 'DEMO - Main Warehouse' AND kind = 'live') <> 1 THEN
        RAISE EXCEPTION 'Expected exactly one live DEMO - Main Warehouse';
    END IF;
END $$;

UPDATE products p
SET name = labels.new_name
FROM warehouses w, (VALUES
    ('DEMO-AX', 'Stage 6 synthetic product AX', 'Rolled Oats - 1.25 kg Bag'),
    ('DEMO-AY', 'Stage 6 synthetic product AY', 'Wholegrain Fusilli - 3 x 450 g Case'),
    ('DEMO-AZ', 'Stage 6 synthetic product AZ', 'Pancake Mix - 3 x 450 g Case'),
    ('DEMO-BX', 'Stage 6 synthetic product BX', 'Laundry Detergent Powder - 1.4 kg Carton'),
    ('DEMO-BY', 'Stage 6 synthetic product BY', 'Red Lentils - 1.4 kg Bag'),
    ('DEMO-BZ', 'Stage 6 synthetic product BZ', 'Chocolate Drink Mix - 3 x 450 g Case'),
    ('DEMO-CX', 'Stage 6 synthetic product CX', 'Arborio Rice - 1.4 kg Bag'),
    ('DEMO-CY', 'Stage 6 synthetic product CY', 'Couscous - 3 x 450 g Case'),
    ('DEMO-CZ', 'Stage 6 synthetic product CZ', 'Breadcrumbs - 3 x 400 g Case')
) AS labels(sku, old_name, new_name)
WHERE w.name = 'DEMO - Main Warehouse' AND w.kind = 'live'
  AND p.warehouse_id = w.id AND p.sku = labels.sku AND p.name = labels.old_name
RETURNING p.sku, p.name;

UPDATE compat_groups g
SET name = labels.new_name
FROM warehouses w, (VALUES
    ('DEMO-A', 'Demo group A', 'Dry Food'),
    ('DEMO-B', 'Demo group B', 'Laundry Detergents')
) AS labels(code, old_name, new_name)
WHERE w.name = 'DEMO - Main Warehouse' AND w.kind = 'live'
  AND g.warehouse_id = w.id AND g.code = labels.code AND g.name = labels.old_name
RETURNING g.code, g.name;

COMMIT;
