BEGIN;
SET LOCAL search_path TO public;
SELECT pg_advisory_xact_lock(20261120, 1);

DO $$
BEGIN
    IF current_database() <> 'warehouse_slotting_defense' THEN
        RAISE EXCEPTION 'This seed requires warehouse_slotting_defense';
    END IF;
END $$;

CREATE TEMP TABLE defense_inventory (
    sku text PRIMARY KEY, name text, length_mm int, width_mm int, height_mm int,
    kg numeric, group_code text, shelf_days int, flow outbound_flow,
    code text, stock_qty int, arrival_qty int, demand int, profile text
) ON COMMIT DROP;

INSERT INTO defense_inventory VALUES
 ('GRC-RICE-1K','Long Grain Rice - 1 kg Bag',220,140,80,1.04,'DEMO-A',540,'picking','DF-03',45,30,125,'X'),
 ('GRC-PASTA-500','Penne Rigate - 500 g Bag',200,120,75,0.53,'DEMO-A',720,'picking','DF-04',60,36,113,'X'),
 ('GRC-FLOUR-1K','Wheat Flour - 1 kg Bag',220,130,80,1.04,'DEMO-A',240,'picking','DF-05',75,24,91,'Y'),
 ('GRC-SUGAR-1K','Granulated Sugar - 1 kg Bag',200,120,85,1.03,'DEMO-A',720,'picking','DF-06',80,0,85,'X'),
 ('GRC-MUESLI-750','Fruit Muesli - 750 g Box',260,155,65,0.81,'DEMO-A',270,'picking','DF-07',65,24,76,'Y'),
 ('GRC-SALT-500','Fine Sea Salt - 500 g Carton',160,90,55,0.53,'DEMO-A',720,'picking','DF-08',80,0,59,'X'),
 ('GRC-LENTIL-500','Green Lentils - 500 g Pouch',170,110,65,0.53,'DEMO-A',540,'picking','DF-09',80,40,44,'Y'),
 ('GRC-COCOA-250','Unsweetened Cocoa - 250 g Tin',145,90,90,0.30,'DEMO-A',540,'picking','DF-10',60,0,42,'Z'),
 ('GRC-COFFEE-500','Ground Coffee - 500 g Brick',190,105,70,0.54,'DEMO-A',365,'picking','DM-01',50,20,37,'Y'),
 ('GRC-CRACKER-200','Rosemary Crackers - 200 g Box',230,110,60,0.23,'DEMO-A',240,'picking','DM-02',55,0,33,'X'),
 ('GRC-TEA-100','English Breakfast Tea - 100 Bags',190,125,70,0.29,'DEMO-A',720,'picking','DM-03',65,0,27,'Y'),
 ('GRC-BEAN-400','Canned Kidney Beans - 400 g',115,75,75,0.47,'DEMO-A',730,'picking','DM-04',95,36,26,'X'),
 ('GRC-TOMATO-500','Tomato Passata - 500 g Carton',165,80,65,0.54,'DEMO-A',365,'picking','DM-05',80,0,24,'Y'),
 ('GRC-OIL-1L','Sunflower Oil - 1 L Bottle',270,85,85,0.97,'DEMO-A',365,'picking','DM-06',82,24,22,'Z'),
 ('GRC-NUTS-250','Roasted Almonds - 250 g Pouch',160,110,65,0.28,'DEMO-A',240,'picking','DM-07',80,18,18,'Y'),
 ('GRC-HONEY-400','Flower Honey - 400 g Jar',120,78,78,0.58,'DEMO-A',730,'shipping','DM-08',70,0,17,'Z'),
 ('HHC-LAUNDRY-2L','Colour Laundry Gel - 2 L Bottle',295,165,105,2.18,'DEMO-B',NULL,'shipping','DR-01',12,10,19,'X'),
 ('HHC-TABLETS-30','Dishwasher Tablets - 30 Pack',190,155,90,0.72,'DEMO-B',NULL,'shipping','DR-02',34,16,16,'Y'),
 ('HHC-SOFT-1L','Fabric Softener - 1 L Bottle',250,110,80,1.08,'DEMO-B',NULL,'shipping','DR-03',55,0,14,'X'),
 ('HHC-STAIN-500','Oxygen Stain Remover - 500 g Tub',165,110,110,0.57,'DEMO-B',NULL,'shipping','DR-04',45,0,13,'Z'),
 ('SUP-TAPE-6','Packing Tape - 6 Roll Pack',300,106,106,1.02,NULL,NULL,'shipping','DR-05',35,12,11,'Y'),
 ('SUP-GLOVE-M','Nitrile Gloves - Medium Box of 100',235,125,75,0.48,NULL,NULL,'shipping','DR-06',80,0,9,'X'),
 ('SUP-LABEL-500','Thermal Labels - 500 Label Roll',110,105,105,0.76,NULL,NULL,'shipping','DR-07',95,16,8,'Z'),
 ('SUP-WIPER-4','Microfiber Cloths - 4 Pack',200,135,80,0.27,NULL,NULL,'shipping','DR-08',95,0,6,'Y');

CREATE TEMP TABLE defense_warehouse ON COMMIT DROP AS
SELECT id FROM warehouses WHERE kind = 'live' AND name = 'DEMO - Main Warehouse';

INSERT INTO products (warehouse_id, sku, name, length_mm, width_mm, height_mm, unit_volume_dm3,
                      unit_weight_kg, compat_group_id, shelf_life_days, outbound_flow)
SELECT w.id, i.sku, i.name, i.length_mm, i.width_mm, i.height_mm,
       (i.length_mm::numeric * i.width_mm * i.height_mm) / 1000000,
       i.kg, g.id, i.shelf_days, i.flow
FROM defense_inventory i CROSS JOIN defense_warehouse w
LEFT JOIN compat_groups g ON g.warehouse_id=w.id AND g.code=i.group_code
ON CONFLICT (warehouse_id, sku) DO NOTHING;

-- October history is separate from the original November ABC/XYZ fixture.
INSERT INTO outbound_history (product_id, event_date, quantity, picks_count)
SELECT p.id, DATE '2026-10-01' + d.day, volume.picks * (1 + d.day % 3), volume.picks
FROM defense_inventory i CROSS JOIN defense_warehouse w
JOIN products p ON p.warehouse_id=w.id AND p.sku=i.sku
CROSS JOIN generate_series(0,29) AS d(day)
CROSS JOIN LATERAL (
    SELECT CASE i.profile WHEN 'X' THEN greatest(1,i.demand+(d.day%5)-2)
           WHEN 'Y' THEN greatest(1,i.demand * (1 + d.day%4) / 3)
           ELSE i.demand * 4 END AS picks
) volume
WHERE i.profile <> 'Z' OR d.day IN (1,8,15,22,29)
ON CONFLICT (product_id,event_date) DO NOTHING;

DO $$
DECLARE
    w bigint := (SELECT id FROM defense_warehouse);
    operator_id bigint;
    item record;
    loc locations%ROWTYPE;
    product products%ROWTYPE;
    placed_id bigint;
    volume numeric;
    weight numeric;
BEGIN
    IF w IS NULL THEN RAISE EXCEPTION 'Load the base demo first'; END IF;
    SELECT id INTO STRICT operator_id FROM users WHERE login='demo_operator' AND is_active AND role='operator';
    FOR item IN SELECT * FROM defense_inventory ORDER BY sku LOOP
        SELECT * INTO STRICT product FROM products WHERE warehouse_id=w AND sku=item.sku AND NOT is_archived;
        SELECT * INTO STRICT loc FROM locations WHERE warehouse_id=w AND code=item.code FOR UPDATE;
        volume := round(item.stock_qty * product.unit_volume_dm3, 3);
        weight := round(item.stock_qty * product.unit_weight_kg, 3);
        IF NOT EXISTS (SELECT 1 FROM batches WHERE warehouse_id=w AND batch_code='STOCK-' || item.sku) THEN
            IF NOT loc.is_active OR loc.occupied_volume_dm3<>0 OR loc.occupied_weight_kg<>0
               OR EXISTS (SELECT 1 FROM batches WHERE current_location_id=loc.id)
               OR volume>loc.volume_capacity_dm3 OR weight>loc.max_weight_kg
               OR product.length_mm>loc.max_length_mm OR product.width_mm>loc.max_width_mm OR product.height_mm>loc.max_height_mm
            THEN RAISE EXCEPTION 'Seed location is occupied or unsuitable: %',loc.code; END IF;
            INSERT INTO batches (warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,
                                 receiving_date,expiry_date,status,current_location_id,placed_at,created_by)
            VALUES (w,product.id,'STOCK-' || item.sku,item.stock_qty,volume,weight,
                    CURRENT_DATE-7,CASE WHEN item.shelf_days IS NOT NULL THEN CURRENT_DATE + item.shelf_days - 7 END,
                    'placed',loc.id,now()-interval '6 days',operator_id)
            RETURNING id INTO placed_id;
            UPDATE locations SET occupied_volume_dm3=volume,occupied_weight_kg=weight,version=version+1 WHERE id=loc.id;
            INSERT INTO stock_movements (warehouse_id,batch_id,to_location_id,movement_type,performed_by,performed_at)
            VALUES (w,placed_id,loc.id,'import',operator_id,now()-interval '6 days');
        END IF;
        IF item.arrival_qty > 0 THEN
            INSERT INTO batches (warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,
                                 receiving_date,expiry_date,created_by)
            VALUES (w,product.id,'IN-' || item.sku,item.arrival_qty,
                    round(item.arrival_qty*product.unit_volume_dm3,3),round(item.arrival_qty*product.unit_weight_kg,3),
                    CURRENT_DATE,CASE WHEN item.shelf_days IS NOT NULL THEN CURRENT_DATE+item.shelf_days END,operator_id)
            ON CONFLICT (warehouse_id,batch_code) DO NOTHING;
        END IF;
    END LOOP;
END $$;

COMMIT;
