-- Change target_count to 100, 200 or 1000 before each run.
BEGIN;
DO $$
DECLARE
    wid bigint;
    target_count integer := 1000;
    existing_count integer;
    generated_count integer;
BEGIN
    SELECT id INTO STRICT wid FROM warehouses WHERE name='DEMO - Main Warehouse' AND kind='live';
    LOCK TABLE public.locations IN SHARE ROW EXCLUSIVE MODE;
    SELECT count(*) INTO existing_count FROM public.locations
    WHERE warehouse_id = wid AND code NOT LIKE 'PERF-S7-%';
    IF existing_count <> 42 OR target_count NOT IN (100, 200, 1000) THEN
        RAISE EXCEPTION 'Unexpected base count or target: %, %', existing_count, target_count;
    END IF;
    SELECT count(*) INTO generated_count FROM public.locations
    WHERE warehouse_id = wid AND code LIKE 'PERF-S7-%';
    IF generated_count > target_count - existing_count THEN
        RAISE EXCEPTION 'Run scenarios in ascending order';
    END IF;
    INSERT INTO public.locations (
        warehouse_id, zone_id, zone_type, code,
        volume_capacity_dm3, max_weight_kg,
        max_length_mm, max_width_mm, max_height_mm,
        distance_to_receiving_m, distance_to_picking_m, distance_to_shipping_m,
        is_active, occupied_volume_dm3, occupied_weight_kg, version
    )
    SELECT wid, t.zone_id, t.zone_type,
        'PERF-S7-' || lpad(n::text, 4, '0'),
        100 + 50 * ((n-1) % 10), 75 + 25 * ((n-1) % 10),
        t.max_length_mm, t.max_width_mm, t.max_height_mm,
        t.distance_to_receiving_m + 2 * (((n-1)/3) % 10),
        t.distance_to_picking_m + 2 * (((n-1)/3) % 10),
        t.distance_to_shipping_m + 2 * (((n-1)/3) % 10),
        true, 0, 0, 0
    FROM generate_series(1, target_count - existing_count) AS g(n)
    JOIN public.locations t ON t.warehouse_id = wid
      AND t.code = CASE (n-1) % 3 WHEN 0 THEN 'DF-01' WHEN 1 THEN 'DM-01' ELSE 'DR-01' END
    WHERE NOT EXISTS (SELECT 1 FROM public.locations l WHERE l.warehouse_id = wid
      AND l.code = 'PERF-S7-' || lpad(n::text, 4, '0'));
    IF (SELECT count(*) FROM public.locations WHERE warehouse_id = wid AND is_active) <> target_count
       OR (SELECT count(*) FROM public.locations WHERE warehouse_id = wid) <> target_count THEN
        RAISE EXCEPTION 'Unexpected final location count';
    END IF;
END $$;
COMMIT;
SELECT count(*) AS total_locations, count(*) FILTER (WHERE is_active) AS active_locations,
       count(*) FILTER (WHERE code LIKE 'PERF-S7-%') AS generated_locations
FROM public.locations WHERE warehouse_id = (SELECT id FROM warehouses WHERE name='DEMO - Main Warehouse' AND kind='live');
