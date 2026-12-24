-- Diagnostic benchmark only. No application database is eligible.
BEGIN;
DO $$
DECLARE
 n integer := __SIZE__;
 w bigint;
 prod bigint;
 prev integer;
BEGIN
 IF current_database() <> 'warehouse_slotting_nfr'
 OR n NOT IN (50,100,200,500,1000,5000,10000)
 OR (SELECT count(*) FROM warehouses) <> 1
 OR EXISTS(SELECT FROM stock_movements)
 OR EXISTS(SELECT FROM recommendations)
 OR EXISTS(SELECT FROM recommendation_items)
 THEN RAISE EXCEPTION 'Invalid or non-test resize fixture'; END IF;
 SELECT id INTO STRICT w FROM warehouses WHERE name LIKE 'nfr_%';
 SELECT p.id INTO STRICT prod FROM products p JOIN compat_groups g ON g.id=p.compat_group_id
 WHERE p.warehouse_id=w AND p.sku='C2' AND g.code='A';
 SELECT count(*) INTO prev FROM locations;
 IF prev <= n OR EXISTS(SELECT FROM locations WHERE warehouse_id<>w OR NOT is_active
  OR code !~ '^L[1-9][0-9]*$')
 OR EXISTS(SELECT FROM locations WHERE substring(code FROM 2)::integer > prev)
 OR (SELECT count(*) FROM batches WHERE status='awaiting_putaway' AND batch_code IN ('C1','C2','C3'))<>3
 OR EXISTS(SELECT FROM batches WHERE warehouse_id<>w OR
  (status='placed' AND (product_id<>prod OR (batch_code<>'OCC' AND batch_code NOT LIKE 'LOAD-L%')))
  OR (status<>'placed' AND (status<>'awaiting_putaway' OR batch_code NOT IN ('C1','C2','C3'))))
 THEN RAISE EXCEPTION 'Unexpected locations or batches'; END IF;
 -- Remove current synthetic occupancy before deleting the high-numbered addresses.
 DELETE FROM batches WHERE warehouse_id=w AND status='placed' AND product_id=prod;
 UPDATE locations SET occupied_volume_dm3=0,occupied_weight_kg=0 WHERE warehouse_id=w;
 DELETE FROM locations WHERE warehouse_id=w AND substring(code FROM 2)::integer > n;
 -- Restore the single occupied address used by the low-occupancy benchmark.
 UPDATE locations SET occupied_volume_dm3=1,occupied_weight_kg=1 WHERE warehouse_id=w AND code='L1';
 INSERT INTO batches(warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,
 receiving_date,expiry_date,status,current_location_id,placed_at)
 SELECT w,prod,'OCC',1,1,1,current_date,current_date+9,'placed',id,now()
 FROM locations WHERE warehouse_id=w AND code='L1';
 IF (SELECT count(*) FROM locations WHERE warehouse_id=w AND is_active)<>n
 OR (SELECT count(*) FROM batches WHERE status='placed')<>1
 OR EXISTS(SELECT FROM v_location_occupancy_drift)
 THEN RAISE EXCEPTION 'Resize verification failed'; END IF;
END $$;
COMMIT;
SELECT count(*) FROM locations WHERE is_active;
