BEGIN;
DO $$
DECLARE
 n int := __SIZE__; pct int := __PCT__; target int; w bigint; prod bigint;
BEGIN
 IF current_database()<>'warehouse_slotting_nfr' OR n NOT IN (1000,5000,10000)
 OR pct NOT IN (50,80,95) OR (SELECT count(*) FROM warehouses)<>1
 OR (SELECT count(*) FROM locations WHERE is_active)<>n
 THEN RAISE EXCEPTION 'Invalid occupancy fixture'; END IF;
 SELECT id INTO STRICT w FROM warehouses WHERE name LIKE 'nfr_%';
 SELECT p.id INTO STRICT prod FROM products p JOIN compat_groups g ON g.id=p.compat_group_id
 WHERE p.warehouse_id=w AND p.sku='C2' AND g.code='A';
 IF EXISTS (SELECT FROM batches WHERE status='placed' AND
  (product_id<>prod OR (batch_code<>'OCC' AND batch_code NOT LIKE 'LOAD-L%')))
 THEN RAISE EXCEPTION 'Unexpected stock'; END IF;
 target:=n*pct/100;
 DELETE FROM batches WHERE warehouse_id=w AND status='placed' AND product_id=prod;
 UPDATE locations SET occupied_volume_dm3=0, occupied_weight_kg=0 WHERE warehouse_id=w;
 -- Stable order across occupancy levels at a given size. Keep three constraint controls empty.
 WITH chosen AS (
  SELECT id,row_number() OVER (ORDER BY md5(code),code) AS rn FROM locations
  WHERE warehouse_id=w AND is_active AND code NOT IN ('L2','L3','L4')
 ), loaded AS (
  UPDATE locations l SET occupied_volume_dm3=CASE WHEN rn%5=0 THEN 50 ELSE 100 END,
   occupied_weight_kg=CASE WHEN rn%5=0 THEN 50 ELSE 100 END
  FROM chosen c WHERE l.id=c.id AND c.rn<=target
  RETURNING l.id,l.code,l.occupied_volume_dm3::int AS units
 )
 INSERT INTO batches(warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,receiving_date,expiry_date,status,current_location_id,placed_at)
 SELECT w,prod,'LOAD-'||code,units,units,units,current_date,current_date+9,'placed',id,now() FROM loaded;
 IF (SELECT count(*) FROM batches WHERE status='placed')<>target
 OR (SELECT count(*) FROM locations WHERE occupied_volume_dm3=100)<>target*4/5
 OR (SELECT count(*) FROM locations WHERE occupied_volume_dm3=50)<>target/5
 OR EXISTS(SELECT FROM v_location_occupancy_drift)
 THEN RAISE EXCEPTION 'Invalid occupancy or batch totals'; END IF;
END $$;
COMMIT;
ANALYZE locations;
ANALYZE batches;
SELECT json_build_array(
 json_agg(id) FILTER (WHERE occupied_volume_dm3=0),
 json_agg(id) FILTER (WHERE occupied_volume_dm3=50))
FROM locations WHERE is_active AND code NOT IN ('L2','L3','L4');
