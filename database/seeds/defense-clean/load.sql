-- Realistic, synthetic defense data. Never execute against a working QA database.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL search_path TO public, pg_catalog;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '120s';

-- Guard before acquiring any locks, even if somebody runs this file directly.
DO $target$
BEGIN
    IF current_database() <> 'warehouse_slotting_defense_clean' THEN
        RAISE EXCEPTION 'This loader is restricted to warehouse_slotting_defense_clean';
    END IF;
END;
$target$;
LOCK TABLE warehouses, zones, locations, compat_groups, compat_conflicts, products,
    batches, outbound_history, stock_movements, users, strategy_configs, classification_runs,
    product_classes, recommendations, recommendation_items, import_jobs, constraint_violations,
    experiments, scenarios, sim_runs, sim_operations, sim_run_metrics IN SHARE ROW EXCLUSIVE MODE;
\ir assert-source.sql

-- Store immutable reference rows in transaction-local snapshots for post-load checks.
CREATE TEMP TABLE saved_users ON COMMIT DROP AS SELECT * FROM users;
CREATE TEMP TABLE saved_configs ON COMMIT DROP AS SELECT * FROM strategy_configs;
CREATE TEMP TABLE saved_locations ON COMMIT DROP AS SELECT
    id, warehouse_id, zone_id, zone_type, code, volume_capacity_dm3, max_weight_kg,
    max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
    distance_to_picking_m, distance_to_shipping_m, is_active FROM locations;
CREATE TEMP TABLE saved_products ON COMMIT DROP AS SELECT * FROM products WHERE id BETWEEN 10 AND 33;
CREATE TEMP TABLE saved_batches ON COMMIT DROP AS SELECT * FROM batches WHERE id BETWEEN 3 AND 39;
CREATE TEMP TABLE saved_movements ON COMMIT DROP AS SELECT * FROM stock_movements WHERE id BETWEEN 1 AND 26;

-- Exact QA / ad hoc rows identified in the audit. No broad prefix-based or cascade delete.
DELETE FROM stock_movements WHERE warehouse_id=1 AND id IN (27,28,29) AND batch_id IN (46,49,51);
DELETE FROM batches WHERE warehouse_id=1 AND id IN (42,43,44,45,46,47,48,49,50,51);

-- History is deliberately regenerated in the clone, including for previously unchanged products.
DELETE FROM outbound_history WHERE product_id IN (SELECT id FROM products WHERE warehouse_id=1);
DELETE FROM products WHERE warehouse_id=1 AND id=34 AND sku='TEST-OAT-001';

UPDATE warehouses SET name='Central Distribution Warehouse' WHERE id=1;
UPDATE zones z SET code=v.code
FROM (VALUES (5,'FWD'),(6,'RSV'),(7,'DSP')) AS v(id,code) WHERE z.id=v.id AND z.warehouse_id=1;
UPDATE compat_groups g SET code=v.code,name=v.name
FROM (VALUES (1,'DRY-FOOD','Dry Food'), (2,'HOUSEHOLD-CHEM','Household Cleaning Products'))
    AS v(id,code,name) WHERE g.id=v.id AND g.warehouse_id=1;

-- Illustrative packed-unit measurements, not supplier specifications.
-- Detergent retains exactly 3 dm3 / 1.5 kg to preserve the full and partial storage cases.
UPDATE products p SET
    sku=v.sku, length_mm=v.l, width_mm=v.w, height_mm=v.h,
    unit_volume_dm3=v.l::numeric*v.w*v.h/1000000,
    unit_weight_kg=v.weight, shelf_life_days=v.life,
    compat_group_id=v.group_id
FROM (VALUES
    (1,'GRC-OATS-1250',250,140,90,1.300,365,1),
    (2,'GRC-FUSILLI-3X450',260,170,150,1.480,540,1),
    (3,'GRC-PANCAKE-3X450',240,180,130,1.470,365,1),
    (4,'HHC-DETERGENT-1400',240,125,100,1.500,730,2),
    (5,'GRC-LENTIL-1400',230,150,85,1.440,540,1),
    (6,'GRC-CHOCOLATE-3X450',250,160,130,1.490,540,1),
    (7,'GRC-ARBORIO-1400',230,145,90,1.440,540,1),
    (8,'GRC-COUSCOUS-3X450',250,160,135,1.480,365,1),
    (9,'GRC-BREADCRUMB-3X400',260,180,135,1.320,270,1)
) AS v(id,sku,l,w,h,weight,life,group_id)
WHERE p.id=v.id AND p.warehouse_id=1;

UPDATE batches SET batch_code=CASE id
    WHEN 1 THEN 'STOCK-HHC-DETERGENT-1400-01'
    WHEN 2 THEN 'STOCK-HHC-DETERGENT-1400-02'
    END
WHERE warehouse_id=1 AND id IN (1,2);

-- Replace the stale comparison pair with new incoming lots (same IDs in this synthetic clone).
UPDATE batches SET
    batch_code='IN-GRC-OATS-1250-' || to_char(CURRENT_DATE,'YYYYMMDD') ||
        CASE id WHEN 40 THEN '-01' ELSE '-02' END,
    receiving_date=CURRENT_DATE,
    expiry_date=CURRENT_DATE + CASE id WHEN 40 THEN 5 ELSE 90 END,
    created_at=transaction_timestamp()
WHERE warehouse_id=1 AND id IN (40,41) AND status='awaiting_putaway';

-- Compute batch totals from the revised packed-unit attributes, following numeric(12,3) rounding.
UPDATE batches b SET
    volume_dm3=round(b.quantity*p.unit_volume_dm3,3),
    weight_kg=round(b.quantity*p.unit_weight_kg,3)
FROM products p WHERE p.id=b.product_id AND b.warehouse_id=1
AND (b.volume_dm3,b.weight_kg) IS DISTINCT FROM
    (round(b.quantity*p.unit_volume_dm3,3),round(b.quantity*p.unit_weight_kg,3));

-- Recompute occupancy from all retained placed batches; increment optimistic lock version
-- only where the physical occupancy actually changes.
WITH totals AS (
    SELECT l.id, coalesce(sum(b.volume_dm3),0) AS v, coalesce(sum(b.weight_kg),0) AS w
    FROM locations l LEFT JOIN batches b ON b.current_location_id=l.id
        AND b.warehouse_id=l.warehouse_id AND b.status='placed'
    WHERE l.warehouse_id=1 GROUP BY l.id
)
UPDATE locations l SET occupied_volume_dm3=t.v,occupied_weight_kg=t.w,version=l.version+1
FROM totals t WHERE l.id=t.id
AND (l.occupied_volume_dm3,l.occupied_weight_kg) IS DISTINCT FROM (t.v,t.w);

-- Unified trailing 90 completed UTC days. Demand profiles describe synthetic behavior,
-- not prescribed ABC/XYZ labels. X: stable, Y: variable, Z: intermittent.
-- No zero rows are inserted (schema requires positive quantities/picks); missing dates are
-- treated as zero by ClassificationService. Units per pick differ by product.
WITH profiles(product_id,profile,base_picks,units_per_pick) AS (
    VALUES
    (1,'X',85,2),(2,'Y',64,2),(3,'Z',180,3),(4,'X',25,2),
    (5,'Y',23,2),(6,'Z',35,3),(7,'X',8,2),(8,'Y',12,2),(9,'Z',12,3),
    (10,'X',110,2),(11,'X',100,2),(12,'Y',75,2),(13,'X',72,2),
    (14,'Y',59,2),(15,'X',48,2),(16,'Y',29,2),(17,'Z',53,3),
    (18,'Y',26,2),(19,'X',27,2),(20,'Y',18,2),(21,'X',23,2),
    (22,'Y',16,2),(23,'Z',43,3),(24,'Y',13,2),(25,'Z',30,3),
    (26,'X',17,3),(27,'Y',13,3),(28,'X',11,3),(29,'Z',20,3),
    (30,'Y',9,4),(31,'X',8,4),(32,'Z',12,4),(33,'Y',5,4)
), days AS (
    SELECT n, CURRENT_DATE-90+n AS event_date FROM generate_series(0,89) n
), demand AS (
    SELECT p.product_id,d.event_date,p.units_per_pick,d.n,
        CASE p.profile
            WHEN 'X' THEN greatest(1, round(p.base_picks *
                (0.85 + ((d.n*19+p.product_id*17)%31)::numeric/100 -
                    CASE WHEN extract(isodow FROM d.event_date) IN (6,7) THEN 0.14 ELSE 0 END))::int)
            WHEN 'Y' THEN greatest(1, round(p.base_picks *
                (CASE ((d.n+p.product_id*3)%10)
                    WHEN 0 THEN 0.15 WHEN 1 THEN 0.20 WHEN 2 THEN 0.25
                    WHEN 3 THEN 0.40 WHEN 4 THEN 0.65 WHEN 5 THEN 0.95
                    WHEN 6 THEN 1.35 WHEN 7 THEN 1.70 WHEN 8 THEN 1.95 ELSE 2.40 END)
                * (0.90 + ((d.n*11+p.product_id*7)%21)::numeric/100))::int)
            ELSE CASE WHEN (d.n+p.product_id*3)%7 IN (1,4) THEN
                greatest(1,round(p.base_picks*(0.75+((d.n*13+p.product_id*11)%51)::numeric/100))::int)
                ELSE 0 END
        END AS picks
    FROM profiles p CROSS JOIN days d
)
INSERT INTO outbound_history(product_id,event_date,quantity,picks_count)
SELECT product_id,event_date,picks*units_per_pick + ((n+product_id)%3)*((picks+4)/5),picks
FROM demand WHERE picks>0 ORDER BY product_id,event_date;

\ir validate.sql

-- These comparisons exclude only explicitly approved fields/rows.
DO $preserve$
BEGIN
    IF EXISTS (SELECT * FROM users EXCEPT SELECT * FROM saved_users)
       OR EXISTS (SELECT * FROM saved_users EXCEPT SELECT * FROM users)
       OR EXISTS (SELECT * FROM strategy_configs EXCEPT SELECT * FROM saved_configs)
       OR EXISTS (SELECT * FROM saved_configs EXCEPT SELECT * FROM strategy_configs)
       OR EXISTS (SELECT * FROM products WHERE id BETWEEN 10 AND 33 EXCEPT SELECT * FROM saved_products)
       OR EXISTS (SELECT * FROM saved_products EXCEPT SELECT * FROM products WHERE id BETWEEN 10 AND 33)
       OR EXISTS (SELECT * FROM batches WHERE id BETWEEN 3 AND 39 EXCEPT SELECT * FROM saved_batches)
       OR EXISTS (SELECT * FROM saved_batches EXCEPT SELECT * FROM batches WHERE id BETWEEN 3 AND 39)
       OR EXISTS (SELECT * FROM stock_movements EXCEPT SELECT * FROM saved_movements)
       OR EXISTS (SELECT * FROM saved_movements EXCEPT SELECT * FROM stock_movements)
       OR EXISTS (
           SELECT id, warehouse_id, zone_id, zone_type, code, volume_capacity_dm3, max_weight_kg,
                  max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
                  distance_to_picking_m, distance_to_shipping_m, is_active FROM locations
           EXCEPT SELECT * FROM saved_locations
       ) THEN
        RAISE EXCEPTION 'A record designated for preservation changed';
    END IF;
END;
$preserve$;
COMMIT;
\echo CLEAN_DATA_COMMITTED
