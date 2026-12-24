-- Stage 6.3-6.4: synthetic ABC/XYZ demand for the LIVE demo warehouse.
-- Run manually, not as a Flyway migration. Classification is run separately via API.
BEGIN;
CREATE TEMP TABLE stage6_profiles (sku text PRIMARY KEY, total_picks integer, profile text) ON COMMIT DROP;
INSERT INTO stage6_profiles VALUES
 ('DEMO-AX',3000,'X'),('DEMO-AY',2800,'Y'),('DEMO-AZ',2200,'Z'),
 ('DEMO-BX',600,'X'),('DEMO-BY',500,'Y'),('DEMO-BZ',400,'Z'),
 ('DEMO-CX',200,'X'),('DEMO-CY',200,'Y'),('DEMO-CZ',100,'Z');
INSERT INTO public.products (warehouse_id,sku,name,length_mm,width_mm,height_mm,unit_volume_dm3,unit_weight_kg,compat_group_id,shelf_life_days,outbound_flow,is_archived)
SELECT 1,sku,'Stage 6 synthetic product ' || right(sku,2),200,150,100,3,1.5,NULL,180,'picking',false
FROM stage6_profiles ORDER BY sku
ON CONFLICT (warehouse_id,sku) DO NOTHING;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM public.products p JOIN stage6_profiles s ON s.sku=p.sku WHERE p.warehouse_id=1 AND (p.name IS DISTINCT FROM 'Stage 6 synthetic product ' || right(s.sku,2) OR p.is_archived OR p.length_mm<>200 OR p.width_mm<>150 OR p.height_mm<>100 OR p.unit_volume_dm3<>3 OR p.unit_weight_kg<>1.5 OR p.compat_group_id IS NOT NULL OR p.shelf_life_days IS DISTINCT FROM 180 OR p.outbound_flow::text<>'picking')) THEN
 RAISE EXCEPTION 'Existing demo SKU has incompatible attributes'; END IF;
END $$;
CREATE TEMP TABLE stage6_expected ON COMMIT DROP AS
SELECT p.id AS product_id, DATE '2026-11-21'+d.day AS event_date,
 CASE s.profile WHEN 'X' THEN s.total_picks/10 WHEN 'Y' THEN s.total_picks/50 * CASE WHEN d.day%2=0 THEN 2 ELSE 8 END ELSE s.total_picks/2 END AS quantity,
 CASE s.profile WHEN 'X' THEN s.total_picks/10 WHEN 'Y' THEN s.total_picks/50 * CASE WHEN d.day%2=0 THEN 2 ELSE 8 END ELSE s.total_picks/2 END AS picks_count
FROM stage6_profiles s JOIN public.products p ON p.warehouse_id=1 AND p.sku=s.sku
CROSS JOIN generate_series(0,9) AS d(day)
WHERE s.profile<>'Z' OR d.day IN (2,7);
INSERT INTO public.outbound_history (product_id,event_date,quantity,picks_count)
SELECT product_id,event_date,quantity,picks_count FROM stage6_expected
ON CONFLICT (product_id,event_date) DO NOTHING;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM stage6_expected e LEFT JOIN public.outbound_history h USING(product_id,event_date) WHERE h.id IS NULL OR h.quantity<>e.quantity OR h.picks_count<>e.picks_count) THEN RAISE EXCEPTION 'Existing demand conflicts with expected fixture'; END IF;
 IF EXISTS (SELECT 1 FROM public.outbound_history h JOIN public.products p ON p.id=h.product_id LEFT JOIN stage6_expected e ON e.product_id=h.product_id AND e.event_date=h.event_date WHERE p.warehouse_id=1 AND NOT p.is_archived AND h.event_date BETWEEN DATE '2026-11-21' AND DATE '2026-11-30' AND e.product_id IS NULL) THEN RAISE EXCEPTION 'Unexpected demand in classification window'; END IF;
END $$;
COMMIT;
-- Expected: 9 products, 66 history rows, 10000 picks.
SELECT p.sku, count(h.id) AS history_records, sum(h.picks_count) AS total_picks, sum(h.quantity) AS total_quantity
FROM public.products p JOIN public.outbound_history h ON h.product_id=p.id
WHERE p.warehouse_id=1 AND p.sku IN ('DEMO-AX','DEMO-AY','DEMO-AZ','DEMO-BX','DEMO-BY','DEMO-BZ','DEMO-CX','DEMO-CY','DEMO-CZ') AND h.event_date BETWEEN DATE '2026-11-21' AND DATE '2026-11-30'
GROUP BY p.sku ORDER BY p.sku;
