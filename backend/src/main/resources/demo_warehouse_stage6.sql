-- Stage 6.1-6.2: development-only extension of the existing live warehouse.
-- Execute manually after Flyway V1-V4, with INSERT/SELECT privileges.
-- Do not run during active placement operations. Existing rows are not updated.
BEGIN;
SET LOCAL search_path TO public;
DO $demo$
DECLARE
    wid bigint;
BEGIN
    PERFORM pg_advisory_xact_lock(20261120, 1);
    SELECT id INTO STRICT wid FROM warehouses
    WHERE name = 'DEMO - Main Warehouse' AND kind = 'live';

    INSERT INTO zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
    VALUES
      (wid, 'DEMO-F', 'Demo Fast Picking', 'storage', 'fast', 'remaining'),
      (wid, 'DEMO-M', 'Demo Middle', 'storage', 'middle', 'middle'),
      (wid, 'DEMO-R', 'Demo Fast Shipping', 'storage', 'remaining', 'fast')
    ON CONFLICT (warehouse_id, code) DO NOTHING;

    IF EXISTS (
      SELECT 1 FROM zones z JOIN (VALUES
        ('DEMO-F','fast','remaining'), ('DEMO-M','middle','middle'),
        ('DEMO-R','remaining','fast')) AS e(code,p,s) ON z.code=e.code
      WHERE z.warehouse_id=wid AND (z.zone_type <> 'storage'
        OR z.tier_to_picking::text IS DISTINCT FROM e.p
        OR z.tier_to_shipping::text IS DISTINCT FROM e.s)
    ) THEN RAISE EXCEPTION 'Existing demo zone conflicts with expected layout'; END IF;

    INSERT INTO locations (warehouse_id, zone_id, zone_type, code,
      volume_capacity_dm3, max_weight_kg, max_length_mm, max_width_mm, max_height_mm,
      distance_to_receiving_m, distance_to_picking_m, distance_to_shipping_m,
      is_active, occupied_volume_dm3, occupied_weight_kg, version)
    SELECT wid, z.id, 'storage', e.prefix || '-' || lpad(g.i::text,2,'0'),
      100 + 50*(g.i-1), 75 + 25*(g.i-1), 1200, 800, 1000,
      e.r + 2*(g.i-1), e.p + 2*(g.i-1), e.s + 2*(g.i-1), true, 0, 0, 0
    FROM (VALUES ('DEMO-F','DF',65,5,65), ('DEMO-M','DM',35,35,35),
                 ('DEMO-R','DR',5,65,5)) AS e(zone_code,prefix,r,p,s)
    JOIN zones z ON z.warehouse_id=wid AND z.code=e.zone_code
    CROSS JOIN generate_series(1,10) AS g(i)
    ON CONFLICT (warehouse_id, code) DO NOTHING;

    IF EXISTS (
      SELECT 1 FROM (VALUES ('DEMO-F','DF',65,5,65), ('DEMO-M','DM',35,35,35),
                           ('DEMO-R','DR',5,65,5)) AS e(zone_code,prefix,r,p,s)
      CROSS JOIN generate_series(1,10) AS g(i)
      JOIN zones z ON z.warehouse_id=wid AND z.code=e.zone_code
      LEFT JOIN locations l ON l.warehouse_id=wid AND l.code=e.prefix || '-' || lpad(g.i::text,2,'0')
      WHERE l.id IS NULL OR l.zone_id<>z.id OR l.volume_capacity_dm3<>100+50*(g.i-1)
        OR l.max_weight_kg<>75+25*(g.i-1) OR l.max_length_mm<>1200 OR l.max_width_mm<>800
        OR l.max_height_mm<>1000 OR l.distance_to_receiving_m<>e.r+2*(g.i-1)
        OR l.distance_to_picking_m<>e.p+2*(g.i-1) OR l.distance_to_shipping_m<>e.s+2*(g.i-1)
    ) THEN RAISE EXCEPTION 'Existing demo location conflicts with expected layout'; END IF;
END;
$demo$;
COMMIT;

SELECT z.code, z.tier_to_picking, z.tier_to_shipping, count(l.id) AS locations_count,
       min(l.distance_to_receiving_m) AS receiving_min, max(l.distance_to_receiving_m) AS receiving_max,
       min(l.distance_to_picking_m) AS picking_min, max(l.distance_to_picking_m) AS picking_max,
       min(l.distance_to_shipping_m) AS shipping_min, max(l.distance_to_shipping_m) AS shipping_max
FROM public.zones z JOIN public.warehouses w ON w.id=z.warehouse_id
LEFT JOIN public.locations l ON l.zone_id=z.id AND l.warehouse_id=w.id
WHERE w.name='DEMO - Main Warehouse' AND w.kind='live'
GROUP BY z.id,z.code,z.tier_to_picking,z.tier_to_shipping ORDER BY z.code;
