BEGIN;
DO $$
DECLARE w bigint; n int := __SIZE__; prev int;
BEGIN
 IF current_database()<>'warehouse_slotting_nfr' OR n NOT IN (50,100,200,500,1000,5000,10000) THEN RAISE EXCEPTION 'Invalid fixture'; END IF;
 SELECT id INTO STRICT w FROM warehouses WHERE name LIKE 'nfr_%';
 SELECT count(*) INTO prev FROM locations WHERE warehouse_id=w;
 IF prev>=n THEN RAISE EXCEPTION 'Invalid growth order'; END IF;
 INSERT INTO locations(warehouse_id,zone_id,zone_type,code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m,is_active,occupied_volume_dm3,occupied_weight_kg,version)
 SELECT w,z.id,'storage','L'||i,CASE WHEN i=2 THEN 5 ELSE 100 END,CASE WHEN i=3 THEN 5 ELSE 100 END,
 CASE WHEN i=4 THEN 50 ELSE 500 END,500,500,1+(i*7)%97,1+(i*13)%101,1+(i*11)%103,true,0,0,0
 FROM generate_series(prev+1,n) i JOIN zones z ON z.warehouse_id=w AND z.code=(ARRAY['F','M','R'])[1+(i%3)];
END $$;
COMMIT;
ANALYZE locations;
ANALYZE batches;
ANALYZE products;
SELECT count(*) FROM locations WHERE is_active;
