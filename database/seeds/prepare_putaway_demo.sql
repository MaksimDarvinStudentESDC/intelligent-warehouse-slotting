-- Prepare a local putaway demonstration after loading the base demo data.
BEGIN;
SET LOCAL search_path TO public;

SELECT pg_advisory_xact_lock(20261120, 1);

DO $$
DECLARE
    demo_warehouse_id bigint;
    demo_product products%ROWTYPE;
    demo_operator_id bigint;
    demo_day date := CURRENT_DATE;
    batch_quantity integer := 12;
    batch_volume numeric;
    batch_weight numeric;
    lot_prefix text := 'OAT-DEMO-' || to_char(demo_day, 'YYYYMMDD');
BEGIN
    SELECT id INTO STRICT demo_warehouse_id
    FROM warehouses
    WHERE name = 'DEMO - Main Warehouse' AND kind = 'live';

    SELECT * INTO STRICT demo_product
    FROM products
    WHERE warehouse_id = demo_warehouse_id AND sku = 'DEMO-AX' AND NOT is_archived
    FOR SHARE;

    SELECT id INTO STRICT demo_operator_id
    FROM users
    WHERE login = 'demo_operator' AND role = 'operator' AND is_active
    FOR SHARE;

    -- Keep both arrivals identical apart from their lot code and expiry date.
    batch_volume := round(batch_quantity * demo_product.unit_volume_dm3, 3);
    batch_weight := round(batch_quantity * demo_product.unit_weight_kg, 3);

    INSERT INTO batches (
        warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
        receiving_date, expiry_date, created_by
    )
    SELECT demo_warehouse_id, demo_product.id, lot_prefix || scenario.suffix,
           batch_quantity, batch_volume, batch_weight, demo_day,
           demo_day + scenario.remaining_days, demo_operator_id
    FROM (VALUES ('-S05', 5), ('-L90', 90)) AS scenario(suffix, remaining_days)
    ON CONFLICT (warehouse_id, batch_code) DO NOTHING;

    -- An already placed demo batch is valid. A conflicting lot code is not.
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('-S05', 5), ('-L90', 90)) AS scenario(suffix, remaining_days)
        JOIN batches b ON b.warehouse_id = demo_warehouse_id
                      AND b.batch_code = lot_prefix || scenario.suffix
        WHERE b.product_id <> demo_product.id
           OR b.quantity <> batch_quantity
           OR b.receiving_date <> demo_day
           OR b.expiry_date IS DISTINCT FROM demo_day + scenario.remaining_days
    ) THEN
        RAISE EXCEPTION 'A putaway demo lot code is already used by a batch with different details';
    END IF;

    UPDATE zones z
    SET name = labels.new_name
    FROM (VALUES
        ('STO', 'Storage', 'General Storage'),
        ('DEMO-F', 'Demo Fast Picking', 'Forward Picking'),
        ('DEMO-M', 'Demo Middle', 'Reserve Storage'),
        ('DEMO-R', 'Demo Fast Shipping', 'Dispatch Storage')
    ) AS labels(code, old_name, new_name)
    WHERE z.warehouse_id = demo_warehouse_id
      AND z.zone_type = 'storage'
      AND z.code = labels.code
      AND z.name = labels.old_name;
END $$;

SELECT z.code AS zone, z.name
FROM zones z
JOIN warehouses w ON w.id = z.warehouse_id
WHERE w.name = 'DEMO - Main Warehouse' AND w.kind = 'live'
  AND z.code IN ('STO', 'DEMO-F', 'DEMO-M', 'DEMO-R')
ORDER BY z.code;

SELECT b.id, b.batch_code, p.name AS product, b.quantity, b.receiving_date,
       b.expiry_date, b.expiry_date - CURRENT_DATE AS days_remaining, b.status
FROM batches b
JOIN products p ON p.id = b.product_id
JOIN warehouses w ON w.id = b.warehouse_id
WHERE w.name = 'DEMO - Main Warehouse' AND w.kind = 'live'
  AND b.batch_code IN (
      'OAT-DEMO-' || to_char(CURRENT_DATE, 'YYYYMMDD') || '-S05',
      'OAT-DEMO-' || to_char(CURRENT_DATE, 'YYYYMMDD') || '-L90'
  )
ORDER BY days_remaining;

COMMIT;
