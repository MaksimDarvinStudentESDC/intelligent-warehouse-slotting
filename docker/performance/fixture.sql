BEGIN;
DO $$
DECLARE
 w bigint; a bigint; b bigint; product bigint; occupied bigint;
BEGIN
 IF current_database() <> 'warehouse_slotting_nfr' OR (SELECT count(*) FROM warehouses) <> 1
 OR EXISTS(SELECT FROM locations) THEN RAISE EXCEPTION 'Not a fresh test database'; END IF;
 SELECT id INTO STRICT w FROM warehouses WHERE name LIKE 'nfr_%';
 INSERT INTO zones(warehouse_id,code,name,zone_type,tier_to_picking,tier_to_shipping)
 VALUES(w,'F','Fast','storage','fast','remaining'),(w,'M','Middle','storage','middle','middle'),(w,'R','Reserve','storage','remaining','fast');
 INSERT INTO compat_groups(warehouse_id,code,name) VALUES(w,'A','Group A') RETURNING id INTO a;
 INSERT INTO compat_groups(warehouse_id,code,name) VALUES(w,'B','Group B') RETURNING id INTO b;
 INSERT INTO compat_conflicts VALUES(w,a,b);
 FOR i IN 1..3 LOOP
  INSERT INTO products(warehouse_id,sku,name,length_mm,width_mm,height_mm,unit_volume_dm3,unit_weight_kg,compat_group_id,shelf_life_days,outbound_flow)
  VALUES(w,'C'||i,'Fixture '||i,100,100,100,1,1,CASE i WHEN 2 THEN a WHEN 3 THEN b END,90,'picking') RETURNING id INTO product;
  INSERT INTO batches(warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,receiving_date,expiry_date)
  VALUES(w,product,'C'||i,10,10,10,current_date,current_date+9);
  IF i=2 THEN
   INSERT INTO locations(warehouse_id,zone_id,zone_type,code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m,is_active,occupied_volume_dm3,occupied_weight_kg,version)
   SELECT w,id,'storage','L1',100,100,500,500,500,1,1,1,true,1,1,0 FROM zones WHERE code='F' AND warehouse_id=w RETURNING id INTO occupied;
   INSERT INTO batches(warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,receiving_date,expiry_date,status,current_location_id,placed_at)
   VALUES(w,product,'OCC',1,1,1,current_date,current_date+9,'placed',occupied,now());
  END IF;
 END LOOP;
END $$;
CREATE EXTENSION IF NOT EXISTS pg_stat_statements;
COMMIT;
SELECT string_agg(id::text,',' ORDER BY batch_code) FROM batches WHERE status='awaiting_putaway';
