-- Intelligent Warehouse Slotting Optimization System
-- Development-only demo dataset: 1 warehouse, 4 zones, 12 storage locations.
-- Run against warehouse_slotting after Flyway V1-V3, as a role with INSERT/SELECT rights.
-- Re-running this script does not duplicate records. Existing demo rows are not overwritten.
BEGIN;
DO $demo$
DECLARE
    v_warehouse_id bigint;
    v_storage_zone_id bigint;
BEGIN
    -- There is no UNIQUE constraint on warehouses.name: serialize this demo seed.
    PERFORM pg_advisory_xact_lock(20261120, 1);

    SELECT id INTO v_warehouse_id
    FROM warehouses
    WHERE name = 'DEMO - Main Warehouse' AND kind = 'live'
    ORDER BY id LIMIT 1;

    IF v_warehouse_id IS NULL THEN
        INSERT INTO warehouses (name, kind)
        VALUES ('DEMO - Main Warehouse', 'live')
        RETURNING id INTO v_warehouse_id;
    END IF;

    INSERT INTO zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
    VALUES
      (v_warehouse_id, 'RCV', 'Receiving', 'receiving', NULL, NULL),
      (v_warehouse_id, 'PCK', 'Picking', 'picking', NULL, NULL),
      (v_warehouse_id, 'SHP', 'Shipping', 'shipping', NULL, NULL),
      (v_warehouse_id, 'STO', 'Storage', 'storage', 'fast', 'middle')
    ON CONFLICT (warehouse_id, code) DO NOTHING;

    SELECT id INTO v_storage_zone_id
    FROM zones
    WHERE warehouse_id = v_warehouse_id AND code = 'STO' AND zone_type = 'storage';

    IF v_storage_zone_id IS NULL THEN
        RAISE EXCEPTION 'Demo storage zone STO is missing or has a conflicting zone_type';
    END IF;

    INSERT INTO locations (
      warehouse_id, zone_id, zone_type, code,
      volume_capacity_dm3, max_weight_kg,
      max_length_mm, max_width_mm, max_height_mm,
      distance_to_receiving_m, distance_to_picking_m, distance_to_shipping_m,
      is_active, occupied_volume_dm3, occupied_weight_kg, version
    ) VALUES
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-01',  100,  60,  600,  500,  500,  10,  5,  9, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-02',  120,  75,  650,  550,  550,  12,  7, 11, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-03',  150, 100,  800,  600,  600,  15, 10, 13, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-04',  200, 130,  900,  650,  700,  18, 13, 16, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-05',  250, 160, 1000,  700,  750,  22, 17, 20, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-06',  300, 200, 1100,  750,  800,  26, 21, 24, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-07',  350, 240, 1200,  800,  850,  30, 25, 28, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-08',  400, 280, 1300,  850,  900,  35, 30, 33, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-09',  450, 320, 1400,  900,  950,  40, 35, 38, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-10',  500, 360, 1500,  950, 1000,  45, 40, 43, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-11',  600, 420, 1600, 1000, 1100,  50, 45, 48, true, 0, 0, 0),
      (v_warehouse_id, v_storage_zone_id, 'storage', 'ST-12',  700, 500, 1800, 1100, 1200,  60, 55, 58, true, 0, 0, 0)
    ON CONFLICT (warehouse_id, code) DO NOTHING;

    RAISE NOTICE 'Demo warehouse id: %, storage zone id: %', v_warehouse_id, v_storage_zone_id;
END;
$demo$;
COMMIT;

-- Verification
SELECT w.id AS warehouse_id, w.name AS warehouse_name,
       (SELECT COUNT(*) FROM zones z WHERE z.warehouse_id = w.id) AS zones_count,
       (SELECT COUNT(*) FROM locations l WHERE l.warehouse_id = w.id) AS locations_count
FROM warehouses w
WHERE w.name = 'DEMO - Main Warehouse' AND w.kind = 'live'
ORDER BY w.id;
