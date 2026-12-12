-- Local demonstration only. Run after Flyway V1-V6 as database administrator.
BEGIN;
SET LOCAL search_path TO public;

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
      (v_warehouse_id, 'STO', 'General Storage', 'storage', 'fast', 'middle')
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
      (wid, 'DEMO-F', 'Forward Picking', 'storage', 'fast', 'remaining'),
      (wid, 'DEMO-M', 'Reserve Storage', 'storage', 'middle', 'middle'),
      (wid, 'DEMO-R', 'Dispatch Storage', 'storage', 'remaining', 'fast')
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

CREATE TEMP TABLE demo_context ON COMMIT DROP AS
SELECT id AS wid FROM warehouses WHERE name='DEMO - Main Warehouse' AND kind='live';

CREATE TEMP TABLE stage6_profiles (
    sku text PRIMARY KEY, total_picks integer, profile text, product_name text
) ON COMMIT DROP;
INSERT INTO stage6_profiles VALUES
    ('DEMO-AX', 3000, 'X', 'Rolled Oats - 1.25 kg Bag'),
    ('DEMO-AY', 2800, 'Y', 'Wholegrain Fusilli - 3 x 450 g Case'),
    ('DEMO-AZ', 2200, 'Z', 'Pancake Mix - 3 x 450 g Case'),
    ('DEMO-BX', 600, 'X', 'Laundry Detergent Powder - 1.4 kg Carton'),
    ('DEMO-BY', 500, 'Y', 'Red Lentils - 1.4 kg Bag'),
    ('DEMO-BZ', 400, 'Z', 'Chocolate Drink Mix - 3 x 450 g Case'),
    ('DEMO-CX', 200, 'X', 'Arborio Rice - 1.4 kg Bag'),
    ('DEMO-CY', 200, 'Y', 'Couscous - 3 x 450 g Case'),
    ('DEMO-CZ', 100, 'Z', 'Breadcrumbs - 3 x 400 g Case');
INSERT INTO public.products (warehouse_id,sku,name,length_mm,width_mm,height_mm,unit_volume_dm3,unit_weight_kg,compat_group_id,shelf_life_days,outbound_flow,is_archived)
SELECT (SELECT wid FROM demo_context),sku,product_name,200,150,100,3,1.5,NULL,180,'picking',false
FROM stage6_profiles ORDER BY sku
ON CONFLICT (warehouse_id,sku) DO NOTHING;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM public.products p JOIN stage6_profiles s ON s.sku=p.sku WHERE p.warehouse_id=(SELECT wid FROM demo_context) AND (p.is_archived OR p.length_mm<>200 OR p.width_mm<>150 OR p.height_mm<>100 OR p.unit_volume_dm3<>3 OR p.unit_weight_kg<>1.5 OR p.shelf_life_days IS DISTINCT FROM 180 OR p.outbound_flow::text<>'picking')) THEN
 RAISE EXCEPTION 'Existing demo SKU has incompatible attributes'; END IF;
END $$;
CREATE TEMP TABLE stage6_expected ON COMMIT DROP AS
SELECT p.id AS product_id, DATE '2026-11-21'+d.day AS event_date,
 CASE s.profile WHEN 'X' THEN s.total_picks/10 WHEN 'Y' THEN s.total_picks/50 * CASE WHEN d.day%2=0 THEN 2 ELSE 8 END ELSE s.total_picks/2 END AS quantity,
 CASE s.profile WHEN 'X' THEN s.total_picks/10 WHEN 'Y' THEN s.total_picks/50 * CASE WHEN d.day%2=0 THEN 2 ELSE 8 END ELSE s.total_picks/2 END AS picks_count
FROM stage6_profiles s JOIN public.products p ON p.warehouse_id=(SELECT wid FROM demo_context) AND p.sku=s.sku
CROSS JOIN generate_series(0,9) AS d(day)
WHERE s.profile<>'Z' OR d.day IN (2,7);
INSERT INTO public.outbound_history (product_id,event_date,quantity,picks_count)
SELECT product_id,event_date,quantity,picks_count FROM stage6_expected
ON CONFLICT (product_id,event_date) DO NOTHING;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM stage6_expected e LEFT JOIN public.outbound_history h USING(product_id,event_date) WHERE h.id IS NULL OR h.quantity<>e.quantity OR h.picks_count<>e.picks_count) THEN RAISE EXCEPTION 'Existing demand conflicts with expected fixture'; END IF;
 IF EXISTS (SELECT 1 FROM public.outbound_history h JOIN public.products p ON p.id=h.product_id LEFT JOIN stage6_expected e ON e.product_id=h.product_id AND e.event_date=h.event_date WHERE p.warehouse_id=(SELECT wid FROM demo_context) AND NOT p.is_archived AND h.event_date BETWEEN DATE '2026-11-21' AND DATE '2026-11-30' AND e.product_id IS NULL) THEN RAISE EXCEPTION 'Unexpected demand in classification window'; END IF;
END $$;


INSERT INTO public.batches (
    warehouse_id,
    product_id,
    batch_code,
    quantity,
    volume_dm3,
    weight_kg,
    receiving_date,
    expiry_date,
    status
)
SELECT
    p.warehouse_id,
    p.id,
    s.batch_code,
    20,
    60.000,
    30.000,
    CURRENT_DATE,
    CURRENT_DATE + s.remaining_days,
    'awaiting_putaway'::batch_status
FROM public.products p
         CROSS JOIN (
    VALUES
        ('DEMO-SHELF-LONG',     180),
        ('DEMO-SHELF-BOUNDARY',  30),
        ('DEMO-SHELF-MEDIUM',    15),
        ('DEMO-SHELF-LOW',        5),
        ('DEMO-SHELF-CRITICAL',   1)
) AS s(batch_code, remaining_days)
WHERE coalesce(current_setting('warehouse.omit_legacy_arrivals', true), 'off') <> 'on'
  AND p.sku = 'DEMO-AX'
  AND p.warehouse_id = (SELECT wid FROM demo_context)
  AND NOT EXISTS (
    SELECT 1
    FROM public.batches b
    WHERE b.warehouse_id = p.warehouse_id
      AND b.batch_code = s.batch_code
);



INSERT INTO public.batches (
    warehouse_id,
    product_id,
    batch_code,
    quantity,
    volume_dm3,
    weight_kg,
    receiving_date,
    expiry_date,
    status
)
SELECT
    p.warehouse_id,
    p.id,
    'DEMO-COMPARE-' || REPLACE(p.sku, 'DEMO-', ''),
    20,
    60.000,
    30.000,
    CURRENT_DATE,
    CURRENT_DATE + 180,
    'awaiting_putaway'::batch_status
FROM public.products p
WHERE coalesce(current_setting('warehouse.omit_legacy_arrivals', true), 'off') <> 'on'
  AND p.warehouse_id = (SELECT wid FROM demo_context) AND p.sku IN (SELECT sku FROM stage6_profiles)
  AND NOT EXISTS (
    SELECT 1
    FROM public.batches b
    WHERE b.warehouse_id = p.warehouse_id
      AND b.batch_code =
          'DEMO-COMPARE-' || REPLACE(p.sku, 'DEMO-', '')
);


INSERT INTO compat_groups (warehouse_id,code,name)
SELECT wid, g.code,g.name FROM demo_context CROSS JOIN (VALUES ('DEMO-A','Dry Food'),('DEMO-B','Laundry Detergents')) g(code,name)
ON CONFLICT (warehouse_id,code) DO NOTHING;
INSERT INTO compat_conflicts (warehouse_id,group_a_id,group_b_id)
SELECT a.warehouse_id,least(a.id,b.id),greatest(a.id,b.id) FROM compat_groups a JOIN compat_groups b USING(warehouse_id)
WHERE a.warehouse_id=(SELECT wid FROM demo_context) AND a.code='DEMO-A' AND b.code='DEMO-B'
ON CONFLICT DO NOTHING;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM products p JOIN compat_groups g ON g.warehouse_id=p.warehouse_id AND g.code=CASE p.sku WHEN 'DEMO-AX' THEN 'DEMO-A' ELSE 'DEMO-B' END WHERE p.warehouse_id=(SELECT wid FROM demo_context) AND p.sku IN ('DEMO-AX','DEMO-BX') AND p.compat_group_id IS NOT NULL AND p.compat_group_id<>g.id) THEN RAISE EXCEPTION 'Conflicting demo compatibility assignment'; END IF;
END $$;
UPDATE products p SET compat_group_id=g.id FROM compat_groups g WHERE p.warehouse_id=(SELECT wid FROM demo_context) AND g.warehouse_id=p.warehouse_id AND p.compat_group_id IS NULL AND ((p.sku='DEMO-AX' AND g.code='DEMO-A') OR (p.sku='DEMO-BX' AND g.code='DEMO-B'));
INSERT INTO users (login,full_name,password_hash,role) VALUES ('demo_operator','Demo Operator','$2y$10$juJjGtii.N07GYAxrh5y5uP92fCAaob6jY7NfwxMthSdyOiS1I2du','operator') ON CONFLICT ((lower(login))) DO NOTHING;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM users WHERE login='demo_operator' AND role='operator' AND is_active) THEN RAISE EXCEPTION 'Conflicting demo account demo_operator'; END IF; END $$;
INSERT INTO users (login,full_name,password_hash,role) VALUES ('demo_manager','Demo Manager','$2y$10$sDCOQhD5m0RfkQ9.9vsCReWFisF.ZlxnHcTgheMEearyhHnFtoATe','manager') ON CONFLICT ((lower(login))) DO NOTHING;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM users WHERE login='demo_manager' AND role='manager' AND is_active) THEN RAISE EXCEPTION 'Conflicting demo account demo_manager'; END IF; END $$;
INSERT INTO users (login,full_name,password_hash,role) VALUES ('demo_planner','Demo Planner','$2y$10$yVYmgOWPsjIeMuPK3wresuUagxXhofZl3fqYMEvEdp1m14JmedG9S','planner') ON CONFLICT ((lower(login))) DO NOTHING;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM users WHERE login='demo_planner' AND role='planner' AND is_active) THEN RAISE EXCEPTION 'Conflicting demo account demo_planner'; END IF; END $$;

-- Insert initial stock only once; never overwrite existing occupancy.
DO $$
DECLARE w bigint := (SELECT wid FROM demo_context); r record; l locations%ROWTYPE; p products%ROWTYPE; bid bigint; uid bigint;
BEGIN
 SELECT id INTO STRICT uid FROM users WHERE login='demo_operator';
 FOR r IN SELECT * FROM (VALUES ('DEMO-STOCK-PARTIAL','ST-03',20),('DEMO-STOCK-FULL','DF-02',50)) AS v(batch_code,location_code,qty) LOOP
   IF EXISTS (SELECT 1 FROM batches WHERE warehouse_id=w AND batch_code=r.batch_code) THEN CONTINUE; END IF;
   SELECT * INTO STRICT l FROM locations WHERE warehouse_id=w AND code=r.location_code FOR UPDATE;
   SELECT * INTO STRICT p FROM products WHERE warehouse_id=w AND sku='DEMO-BX';
   IF NOT l.is_active OR l.occupied_volume_dm3<>0 OR l.occupied_weight_kg<>0 OR EXISTS (SELECT 1 FROM batches WHERE current_location_id=l.id) OR r.qty*p.unit_volume_dm3>l.volume_capacity_dm3 OR r.qty*p.unit_weight_kg>l.max_weight_kg OR p.length_mm>l.max_length_mm OR p.width_mm>l.max_width_mm OR p.height_mm>l.max_height_mm THEN RAISE EXCEPTION 'Demo stock target not empty or unsuitable: %',l.code; END IF;
   INSERT INTO batches (warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,receiving_date,expiry_date,status,current_location_id,placed_at,created_by)
   VALUES (w,p.id,r.batch_code,r.qty,r.qty*p.unit_volume_dm3,r.qty*p.unit_weight_kg,CURRENT_DATE,CURRENT_DATE+180,'placed',l.id,now(),uid) RETURNING id INTO bid;
   UPDATE locations SET occupied_volume_dm3=r.qty*p.unit_volume_dm3,occupied_weight_kg=r.qty*p.unit_weight_kg,version=version+1 WHERE id=l.id;
   INSERT INTO stock_movements (warehouse_id,batch_id,to_location_id,movement_type,performed_by) VALUES (w,bid,l.id,'import',uid);
 END LOOP;
END $$;
COMMIT;
