-- Expected snapshot from the read-only audit of 2026-12-27.
-- Run only inside the guarded load transaction.
DO $guard$
BEGIN
    IF current_database() <> 'warehouse_slotting_defense_clean' THEN
        RAISE EXCEPTION 'Wrong database: %', current_database();
    END IF;
    IF (SELECT count(*) FROM warehouses) <> 1 OR EXISTS (
        SELECT id, name, kind::text FROM warehouses
        EXCEPT VALUES
            (1, 'DEMO - Main Warehouse', 'live')
    ) THEN RAISE EXCEPTION 'Audited warehouses rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM products p LEFT JOIN compat_groups g ON g.id=p.compat_group_id) <> 34 OR EXISTS (
        SELECT p.id, p.warehouse_id, p.sku, p.name, p.length_mm, p.width_mm, p.height_mm, p.unit_volume_dm3, p.unit_weight_kg, p.shelf_life_days, p.outbound_flow::text, g.code, p.is_archived FROM products p LEFT JOIN compat_groups g ON g.id=p.compat_group_id
        EXCEPT VALUES
            (1, 1, 'DEMO-AX', 'Rolled Oats - 1.25 kg Bag', 200, 150, 100, 3.000000, 1.500, 180, 'picking', 'DEMO-A', false),
            (2, 1, 'DEMO-AY', 'Wholegrain Fusilli - 3 x 450 g Case', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (3, 1, 'DEMO-AZ', 'Pancake Mix - 3 x 450 g Case', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (4, 1, 'DEMO-BX', 'Laundry Detergent Powder - 1.4 kg Carton', 200, 150, 100, 3.000000, 1.500, 180, 'picking', 'DEMO-B', false),
            (5, 1, 'DEMO-BY', 'Red Lentils - 1.4 kg Bag', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (6, 1, 'DEMO-BZ', 'Chocolate Drink Mix - 3 x 450 g Case', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (7, 1, 'DEMO-CX', 'Arborio Rice - 1.4 kg Bag', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (8, 1, 'DEMO-CY', 'Couscous - 3 x 450 g Case', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (9, 1, 'DEMO-CZ', 'Breadcrumbs - 3 x 400 g Case', 200, 150, 100, 3.000000, 1.500, 180, 'picking', NULL, false),
            (21, 1, 'GRC-BEAN-400', 'Canned Kidney Beans - 400 g', 115, 75, 75, 0.646875, 0.470, 730, 'picking', 'DEMO-A', false),
            (17, 1, 'GRC-COCOA-250', 'Unsweetened Cocoa - 250 g Tin', 145, 90, 90, 1.174500, 0.300, 540, 'picking', 'DEMO-A', false),
            (18, 1, 'GRC-COFFEE-500', 'Ground Coffee - 500 g Brick', 190, 105, 70, 1.396500, 0.540, 365, 'picking', 'DEMO-A', false),
            (19, 1, 'GRC-CRACKER-200', 'Rosemary Crackers - 200 g Box', 230, 110, 60, 1.518000, 0.230, 240, 'picking', 'DEMO-A', false),
            (12, 1, 'GRC-FLOUR-1K', 'Wheat Flour - 1 kg Bag', 220, 130, 80, 2.288000, 1.040, 240, 'picking', 'DEMO-A', false),
            (25, 1, 'GRC-HONEY-400', 'Flower Honey - 400 g Jar', 120, 78, 78, 0.730080, 0.580, 730, 'shipping', 'DEMO-A', false),
            (16, 1, 'GRC-LENTIL-500', 'Green Lentils - 500 g Pouch', 170, 110, 65, 1.215500, 0.530, 540, 'picking', 'DEMO-A', false),
            (14, 1, 'GRC-MUESLI-750', 'Fruit Muesli - 750 g Box', 260, 155, 65, 2.619500, 0.810, 270, 'picking', 'DEMO-A', false),
            (24, 1, 'GRC-NUTS-250', 'Roasted Almonds - 250 g Pouch', 160, 110, 65, 1.144000, 0.280, 240, 'picking', 'DEMO-A', false),
            (23, 1, 'GRC-OIL-1L', 'Sunflower Oil - 1 L Bottle', 270, 85, 85, 1.950750, 0.970, 365, 'picking', 'DEMO-A', false),
            (11, 1, 'GRC-PASTA-500', 'Penne Rigate - 500 g Bag', 200, 120, 75, 1.800000, 0.530, 720, 'picking', 'DEMO-A', false),
            (10, 1, 'GRC-RICE-1K', 'Long Grain Rice - 1 kg Bag', 220, 140, 80, 2.464000, 1.040, 540, 'picking', 'DEMO-A', false),
            (15, 1, 'GRC-SALT-500', 'Fine Sea Salt - 500 g Carton', 160, 90, 55, 0.792000, 0.530, 720, 'picking', 'DEMO-A', false),
            (13, 1, 'GRC-SUGAR-1K', 'Granulated Sugar - 1 kg Bag', 200, 120, 85, 2.040000, 1.030, 720, 'picking', 'DEMO-A', false),
            (20, 1, 'GRC-TEA-100', 'English Breakfast Tea - 100 Bags', 190, 125, 70, 1.662500, 0.290, 720, 'picking', 'DEMO-A', false),
            (22, 1, 'GRC-TOMATO-500', 'Tomato Passata - 500 g Carton', 165, 80, 65, 0.858000, 0.540, 365, 'picking', 'DEMO-A', false),
            (26, 1, 'HHC-LAUNDRY-2L', 'Colour Laundry Gel - 2 L Bottle', 295, 165, 105, 5.110875, 2.180, NULL, 'shipping', 'DEMO-B', false),
            (28, 1, 'HHC-SOFT-1L', 'Fabric Softener - 1 L Bottle', 250, 110, 80, 2.200000, 1.080, NULL, 'shipping', 'DEMO-B', false),
            (29, 1, 'HHC-STAIN-500', 'Oxygen Stain Remover - 500 g Tub', 165, 110, 110, 1.996500, 0.570, NULL, 'shipping', 'DEMO-B', false),
            (27, 1, 'HHC-TABLETS-30', 'Dishwasher Tablets - 30 Pack', 190, 155, 90, 2.650500, 0.720, NULL, 'shipping', 'DEMO-B', false),
            (31, 1, 'SUP-GLOVE-M', 'Nitrile Gloves - Medium Box of 100', 235, 125, 75, 2.203125, 0.480, NULL, 'shipping', NULL, false),
            (32, 1, 'SUP-LABEL-500', 'Thermal Labels - 500 Label Roll', 110, 105, 105, 1.212750, 0.760, NULL, 'shipping', NULL, false),
            (30, 1, 'SUP-TAPE-6', 'Packing Tape - 6 Roll Pack', 300, 106, 106, 3.370800, 1.020, NULL, 'shipping', NULL, false),
            (33, 1, 'SUP-WIPER-4', 'Microfiber Cloths - 4 Pack', 200, 135, 80, 2.160000, 0.270, NULL, 'shipping', NULL, false),
            (34, 1, 'TEST-OAT-001', 'Rolled Oats – 2 kg Bag', 250, 149, 300, 11.175000, 2.000, 180, 'picking', NULL, false)
    ) THEN RAISE EXCEPTION 'Audited products rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM zones) <> 7 OR EXISTS (
        SELECT id, warehouse_id, code, name, zone_type::text, tier_to_picking::text, tier_to_shipping::text FROM zones
        EXCEPT VALUES
            (5, 1, 'DEMO-F', 'Forward Picking', 'storage', 'fast', 'remaining'),
            (6, 1, 'DEMO-M', 'Reserve Storage', 'storage', 'middle', 'middle'),
            (7, 1, 'DEMO-R', 'Dispatch Storage', 'storage', 'remaining', 'fast'),
            (2, 1, 'PCK', 'Picking', 'picking', NULL, NULL),
            (1, 1, 'RCV', 'Receiving', 'receiving', NULL, NULL),
            (3, 1, 'SHP', 'Shipping', 'shipping', NULL, NULL),
            (4, 1, 'STO', 'General Storage', 'storage', 'fast', 'middle')
    ) THEN RAISE EXCEPTION 'Audited zones rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM locations l JOIN zones z ON z.id=l.zone_id) <> 42 OR EXISTS (
        SELECT l.id, l.warehouse_id, l.code, z.code, l.is_active, l.volume_capacity_dm3, l.occupied_volume_dm3, l.max_weight_kg, l.occupied_weight_kg, l.max_length_mm, l.max_width_mm, l.max_height_mm, l.distance_to_receiving_m, l.distance_to_picking_m, l.distance_to_shipping_m FROM locations l JOIN zones z ON z.id=l.zone_id
        EXCEPT VALUES
            (13, 1, 'DF-01', 'DEMO-F', true, 100.000, 0.000, 75.000, 0.000, 1200, 800, 1000, 65.00, 5.00, 65.00),
            (14, 1, 'DF-02', 'DEMO-F', true, 150.000, 150.000, 100.000, 75.000, 1200, 800, 1000, 67.00, 7.00, 67.00),
            (15, 1, 'DF-03', 'DEMO-F', true, 200.000, 110.880, 125.000, 46.800, 1200, 800, 1000, 69.00, 9.00, 69.00),
            (16, 1, 'DF-04', 'DEMO-F', true, 250.000, 108.000, 150.000, 31.800, 1200, 800, 1000, 71.00, 11.00, 71.00),
            (17, 1, 'DF-05', 'DEMO-F', true, 300.000, 171.600, 175.000, 78.000, 1200, 800, 1000, 73.00, 13.00, 73.00),
            (18, 1, 'DF-06', 'DEMO-F', true, 350.000, 163.200, 200.000, 82.400, 1200, 800, 1000, 75.00, 15.00, 75.00),
            (19, 1, 'DF-07', 'DEMO-F', true, 400.000, 170.268, 225.000, 52.650, 1200, 800, 1000, 77.00, 17.00, 77.00),
            (20, 1, 'DF-08', 'DEMO-F', true, 450.000, 63.360, 250.000, 42.400, 1200, 800, 1000, 79.00, 19.00, 79.00),
            (21, 1, 'DF-09', 'DEMO-F', true, 500.000, 97.240, 275.000, 42.400, 1200, 800, 1000, 81.00, 21.00, 81.00),
            (22, 1, 'DF-10', 'DEMO-F', true, 550.000, 70.470, 300.000, 18.000, 1200, 800, 1000, 83.00, 23.00, 83.00),
            (23, 1, 'DM-01', 'DEMO-M', true, 100.000, 69.825, 75.000, 27.000, 1200, 800, 1000, 35.00, 35.00, 35.00),
            (24, 1, 'DM-02', 'DEMO-M', true, 150.000, 83.490, 100.000, 12.650, 1200, 800, 1000, 37.00, 37.00, 37.00),
            (25, 1, 'DM-03', 'DEMO-M', true, 200.000, 108.063, 125.000, 18.850, 1200, 800, 1000, 39.00, 39.00, 39.00),
            (26, 1, 'DM-04', 'DEMO-M', true, 250.000, 61.453, 150.000, 44.650, 1200, 800, 1000, 41.00, 41.00, 41.00),
            (27, 1, 'DM-05', 'DEMO-M', true, 300.000, 68.640, 175.000, 43.200, 1200, 800, 1000, 43.00, 43.00, 43.00),
            (28, 1, 'DM-06', 'DEMO-M', true, 350.000, 159.962, 200.000, 79.540, 1200, 800, 1000, 45.00, 45.00, 45.00),
            (29, 1, 'DM-07', 'DEMO-M', true, 400.000, 91.520, 225.000, 22.400, 1200, 800, 1000, 47.00, 47.00, 47.00),
            (30, 1, 'DM-08', 'DEMO-M', true, 450.000, 51.106, 250.000, 40.600, 1200, 800, 1000, 49.00, 49.00, 49.00),
            (31, 1, 'DM-09', 'DEMO-M', true, 500.000, 0.000, 275.000, 0.000, 1200, 800, 1000, 51.00, 51.00, 51.00),
            (32, 1, 'DM-10', 'DEMO-M', true, 550.000, 0.000, 300.000, 0.000, 1200, 800, 1000, 53.00, 53.00, 53.00),
            (33, 1, 'DR-01', 'DEMO-R', true, 100.000, 61.331, 75.000, 26.160, 1200, 800, 1000, 5.00, 65.00, 5.00),
            (34, 1, 'DR-02', 'DEMO-R', true, 150.000, 90.117, 100.000, 24.480, 1200, 800, 1000, 7.00, 67.00, 7.00),
            (35, 1, 'DR-03', 'DEMO-R', true, 200.000, 121.000, 125.000, 59.400, 1200, 800, 1000, 9.00, 69.00, 9.00),
            (36, 1, 'DR-04', 'DEMO-R', true, 250.000, 89.843, 150.000, 25.650, 1200, 800, 1000, 11.00, 71.00, 11.00),
            (37, 1, 'DR-05', 'DEMO-R', true, 300.000, 117.978, 175.000, 35.700, 1200, 800, 1000, 13.00, 73.00, 13.00),
            (38, 1, 'DR-06', 'DEMO-R', true, 350.000, 176.250, 200.000, 38.400, 1200, 800, 1000, 15.00, 75.00, 15.00),
            (39, 1, 'DR-07', 'DEMO-R', true, 400.000, 115.211, 225.000, 72.200, 1200, 800, 1000, 17.00, 77.00, 17.00),
            (40, 1, 'DR-08', 'DEMO-R', true, 450.000, 205.200, 250.000, 25.650, 1200, 800, 1000, 19.00, 79.00, 19.00),
            (41, 1, 'DR-09', 'DEMO-R', true, 500.000, 0.000, 275.000, 0.000, 1200, 800, 1000, 21.00, 81.00, 21.00),
            (42, 1, 'DR-10', 'DEMO-R', true, 550.000, 0.000, 300.000, 0.000, 1200, 800, 1000, 23.00, 83.00, 23.00),
            (1, 1, 'ST-01', 'STO', true, 100.000, 45.000, 60.000, 22.500, 600, 500, 500, 10.00, 5.00, 9.00),
            (2, 1, 'ST-02', 'STO', true, 120.000, 0.000, 75.000, 0.000, 650, 550, 550, 12.00, 7.00, 11.00),
            (3, 1, 'ST-03', 'STO', true, 150.000, 60.000, 100.000, 30.000, 800, 600, 600, 15.00, 10.00, 13.00),
            (4, 1, 'ST-04', 'STO', true, 200.000, 0.000, 130.000, 0.000, 900, 650, 700, 18.00, 13.00, 16.00),
            (5, 1, 'ST-05', 'STO', true, 250.000, 0.000, 160.000, 0.000, 1000, 700, 750, 22.00, 17.00, 20.00),
            (6, 1, 'ST-06', 'STO', true, 300.000, 0.000, 200.000, 0.000, 1100, 750, 800, 26.00, 21.00, 24.00),
            (7, 1, 'ST-07', 'STO', true, 350.000, 0.000, 240.000, 0.000, 1200, 800, 850, 30.00, 25.00, 28.00),
            (8, 1, 'ST-08', 'STO', true, 400.000, 0.000, 280.000, 0.000, 1300, 850, 900, 35.00, 30.00, 33.00),
            (9, 1, 'ST-09', 'STO', true, 450.000, 0.000, 320.000, 0.000, 1400, 900, 950, 40.00, 35.00, 38.00),
            (10, 1, 'ST-10', 'STO', true, 500.000, 0.000, 360.000, 0.000, 1500, 950, 1000, 45.00, 40.00, 43.00),
            (11, 1, 'ST-11', 'STO', true, 600.000, 0.000, 420.000, 0.000, 1600, 1000, 1100, 50.00, 45.00, 48.00),
            (12, 1, 'ST-12', 'STO', true, 700.000, 0.000, 500.000, 0.000, 1800, 1100, 1200, 60.00, 55.00, 58.00)
    ) THEN RAISE EXCEPTION 'Audited locations rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM batches b JOIN products p ON p.id=b.product_id LEFT JOIN locations l ON l.id=b.current_location_id) <> 51 OR EXISTS (
        SELECT b.id, b.warehouse_id, b.batch_code, p.sku, b.quantity, b.volume_dm3, b.weight_kg, b.receiving_date, b.expiry_date, b.status::text, l.code FROM batches b JOIN products p ON p.id=b.product_id LEFT JOIN locations l ON l.id=b.current_location_id
        EXCEPT VALUES
            (42, 1, 'BATCH-SCORE-002', 'DEMO-CX', 9, 27.000, 13.500, '2026-12-10'::date, NULL, 'awaiting_putaway', NULL),
            (4, 1, 'IN-GRC-BEAN-400', 'GRC-BEAN-400', 36, 23.288, 16.920, '2026-12-10'::date, '2028-12-09'::date, 'awaiting_putaway', NULL),
            (44, 1, 'IN-GRC-BEAN-407897', 'GRC-BEAN-400', 39, 25.228, 18.330, '2026-12-12'::date, '2028-05-30'::date, 'awaiting_putaway', NULL),
            (45, 1, 'IN-GRC-BEAN-4078970', 'GRC-BEAN-400', 20, 12.938, 9.400, '2026-12-12'::date, '2028-05-30'::date, 'awaiting_putaway', NULL),
            (47, 1, 'IN-GRC-BEAN-407897679689098', 'GRC-COCOA-250', 4, 4.698, 1.200, '2026-12-12'::date, NULL, 'awaiting_putaway', NULL),
            (7, 1, 'IN-GRC-COFFEE-500', 'GRC-COFFEE-500', 20, 27.930, 10.800, '2026-12-10'::date, '2027-12-10'::date, 'awaiting_putaway', NULL),
            (10, 1, 'IN-GRC-FLOUR-1K', 'GRC-FLOUR-1K', 24, 54.912, 24.960, '2026-12-10'::date, '2027-08-07'::date, 'awaiting_putaway', NULL),
            (13, 1, 'IN-GRC-LENTIL-500', 'GRC-LENTIL-500', 40, 48.620, 21.200, '2026-12-10'::date, '2028-06-02'::date, 'awaiting_putaway', NULL),
            (15, 1, 'IN-GRC-MUESLI-750', 'GRC-MUESLI-750', 24, 62.868, 19.440, '2026-12-10'::date, '2027-09-06'::date, 'awaiting_putaway', NULL),
            (17, 1, 'IN-GRC-NUTS-250', 'GRC-NUTS-250', 18, 20.592, 5.040, '2026-12-10'::date, '2027-08-07'::date, 'awaiting_putaway', NULL),
            (19, 1, 'IN-GRC-OIL-1L', 'GRC-OIL-1L', 24, 46.818, 23.280, '2026-12-10'::date, '2027-12-10'::date, 'awaiting_putaway', NULL),
            (21, 1, 'IN-GRC-PASTA-500', 'GRC-PASTA-500', 36, 64.800, 19.080, '2026-12-10'::date, '2028-11-29'::date, 'awaiting_putaway', NULL),
            (23, 1, 'IN-GRC-RICE-1K', 'GRC-RICE-1K', 30, 73.920, 31.200, '2026-12-10'::date, '2028-06-02'::date, 'awaiting_putaway', NULL),
            (29, 1, 'IN-HHC-LAUNDRY-2L', 'HHC-LAUNDRY-2L', 10, 51.109, 21.800, '2026-12-10'::date, NULL, 'awaiting_putaway', NULL),
            (33, 1, 'IN-HHC-TABLETS-30', 'HHC-TABLETS-30', 16, 42.408, 11.520, '2026-12-10'::date, NULL, 'awaiting_putaway', NULL),
            (36, 1, 'IN-SUP-LABEL-500', 'SUP-LABEL-500', 16, 19.404, 12.160, '2026-12-10'::date, NULL, 'awaiting_putaway', NULL),
            (38, 1, 'IN-SUP-TAPE-6', 'SUP-TAPE-6', 12, 40.450, 12.240, '2026-12-10'::date, NULL, 'awaiting_putaway', NULL),
            (41, 1, 'OAT-DEMO-20261210-L90', 'DEMO-AX', 12, 36.000, 18.000, '2026-12-10'::date, '2027-03-10'::date, 'awaiting_putaway', NULL),
            (40, 1, 'OAT-DEMO-20261210-S05', 'DEMO-AX', 12, 36.000, 18.000, '2026-12-10'::date, '2026-12-15'::date, 'awaiting_putaway', NULL),
            (48, 1, 'QA-M02-20261226-0', 'DEMO-AX', 1, 3.000, 1.500, '2026-12-26'::date, '2027-03-26'::date, 'awaiting_putaway', NULL),
            (50, 1, 'QA-M06-A-20261226', 'DEMO-AX', 1, 3.000, 1.500, '2026-12-26'::date, '2027-03-26'::date, 'awaiting_putaway', NULL),
            (43, 1, 'TEST-UNKNOWN-PRODUCT', 'DEMO-AX', 4, 12.000, 6.000, '2026-12-10'::date, NULL, 'awaiting_putaway', NULL),
            (2, 1, 'DEMO-STOCK-FULL', 'DEMO-BX', 50, 150.000, 75.000, '2026-12-10'::date, '2027-06-08'::date, 'placed', 'DF-02'),
            (1, 1, 'DEMO-STOCK-PARTIAL', 'DEMO-BX', 20, 60.000, 30.000, '2026-12-10'::date, '2027-06-08'::date, 'placed', 'ST-03'),
            (46, 1, 'IN-GRC-BEAN-40789767968', 'DEMO-CY', 12, 36.000, 18.000, '2026-12-12'::date, NULL, 'placed', 'ST-01'),
            (49, 1, 'QA-M02-20261226-01', 'DEMO-AX', 2, 6.000, 3.000, '2026-12-26'::date, '2027-03-26'::date, 'placed', 'ST-01'),
            (51, 1, 'QA-M06-B-20261226', 'DEMO-AX', 1, 3.000, 1.500, '2026-12-26'::date, '2027-03-26'::date, 'placed', 'ST-01'),
            (3, 1, 'STOCK-GRC-BEAN-400', 'GRC-BEAN-400', 95, 61.453, 44.650, '2026-12-03'::date, '2028-12-02'::date, 'placed', 'DM-04'),
            (5, 1, 'STOCK-GRC-COCOA-250', 'GRC-COCOA-250', 60, 70.470, 18.000, '2026-12-03'::date, '2028-05-26'::date, 'placed', 'DF-10'),
            (6, 1, 'STOCK-GRC-COFFEE-500', 'GRC-COFFEE-500', 50, 69.825, 27.000, '2026-12-03'::date, '2027-12-03'::date, 'placed', 'DM-01'),
            (8, 1, 'STOCK-GRC-CRACKER-200', 'GRC-CRACKER-200', 55, 83.490, 12.650, '2026-12-03'::date, '2027-07-31'::date, 'placed', 'DM-02'),
            (9, 1, 'STOCK-GRC-FLOUR-1K', 'GRC-FLOUR-1K', 75, 171.600, 78.000, '2026-12-03'::date, '2027-07-31'::date, 'placed', 'DF-05'),
            (11, 1, 'STOCK-GRC-HONEY-400', 'GRC-HONEY-400', 70, 51.106, 40.600, '2026-12-03'::date, '2028-12-02'::date, 'placed', 'DM-08'),
            (12, 1, 'STOCK-GRC-LENTIL-500', 'GRC-LENTIL-500', 80, 97.240, 42.400, '2026-12-03'::date, '2028-05-26'::date, 'placed', 'DF-09'),
            (14, 1, 'STOCK-GRC-MUESLI-750', 'GRC-MUESLI-750', 65, 170.268, 52.650, '2026-12-03'::date, '2027-08-30'::date, 'placed', 'DF-07'),
            (16, 1, 'STOCK-GRC-NUTS-250', 'GRC-NUTS-250', 80, 91.520, 22.400, '2026-12-03'::date, '2027-07-31'::date, 'placed', 'DM-07'),
            (18, 1, 'STOCK-GRC-OIL-1L', 'GRC-OIL-1L', 82, 159.962, 79.540, '2026-12-03'::date, '2027-12-03'::date, 'placed', 'DM-06'),
            (20, 1, 'STOCK-GRC-PASTA-500', 'GRC-PASTA-500', 60, 108.000, 31.800, '2026-12-03'::date, '2028-11-22'::date, 'placed', 'DF-04'),
            (22, 1, 'STOCK-GRC-RICE-1K', 'GRC-RICE-1K', 45, 110.880, 46.800, '2026-12-03'::date, '2028-05-26'::date, 'placed', 'DF-03'),
            (24, 1, 'STOCK-GRC-SALT-500', 'GRC-SALT-500', 80, 63.360, 42.400, '2026-12-03'::date, '2028-11-22'::date, 'placed', 'DF-08'),
            (25, 1, 'STOCK-GRC-SUGAR-1K', 'GRC-SUGAR-1K', 80, 163.200, 82.400, '2026-12-03'::date, '2028-11-22'::date, 'placed', 'DF-06'),
            (26, 1, 'STOCK-GRC-TEA-100', 'GRC-TEA-100', 65, 108.063, 18.850, '2026-12-03'::date, '2028-11-22'::date, 'placed', 'DM-03'),
            (27, 1, 'STOCK-GRC-TOMATO-500', 'GRC-TOMATO-500', 80, 68.640, 43.200, '2026-12-03'::date, '2027-12-03'::date, 'placed', 'DM-05'),
            (28, 1, 'STOCK-HHC-LAUNDRY-2L', 'HHC-LAUNDRY-2L', 12, 61.331, 26.160, '2026-12-03'::date, NULL, 'placed', 'DR-01'),
            (30, 1, 'STOCK-HHC-SOFT-1L', 'HHC-SOFT-1L', 55, 121.000, 59.400, '2026-12-03'::date, NULL, 'placed', 'DR-03'),
            (31, 1, 'STOCK-HHC-STAIN-500', 'HHC-STAIN-500', 45, 89.843, 25.650, '2026-12-03'::date, NULL, 'placed', 'DR-04'),
            (32, 1, 'STOCK-HHC-TABLETS-30', 'HHC-TABLETS-30', 34, 90.117, 24.480, '2026-12-03'::date, NULL, 'placed', 'DR-02'),
            (34, 1, 'STOCK-SUP-GLOVE-M', 'SUP-GLOVE-M', 80, 176.250, 38.400, '2026-12-03'::date, NULL, 'placed', 'DR-06'),
            (35, 1, 'STOCK-SUP-LABEL-500', 'SUP-LABEL-500', 95, 115.211, 72.200, '2026-12-03'::date, NULL, 'placed', 'DR-07'),
            (37, 1, 'STOCK-SUP-TAPE-6', 'SUP-TAPE-6', 35, 117.978, 35.700, '2026-12-03'::date, NULL, 'placed', 'DR-05'),
            (39, 1, 'STOCK-SUP-WIPER-4', 'SUP-WIPER-4', 95, 205.200, 25.650, '2026-12-03'::date, NULL, 'placed', 'DR-08')
    ) THEN RAISE EXCEPTION 'Audited batches rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM stock_movements m JOIN batches b ON b.id=m.batch_id LEFT JOIN locations f ON f.id=m.from_location_id JOIN locations t ON t.id=m.to_location_id) <> 29 OR EXISTS (
        SELECT m.id, m.warehouse_id, b.batch_code, m.movement_type::text, f.code, t.code, m.is_override FROM stock_movements m JOIN batches b ON b.id=m.batch_id LEFT JOIN locations f ON f.id=m.from_location_id JOIN locations t ON t.id=m.to_location_id
        EXCEPT VALUES
            (29, 1, 'QA-M06-B-20261226', 'putaway', NULL, 'ST-01', false),
            (28, 1, 'QA-M02-20261226-01', 'putaway', NULL, 'ST-01', false),
            (27, 1, 'IN-GRC-BEAN-40789767968', 'putaway', NULL, 'ST-01', false),
            (2, 1, 'DEMO-STOCK-FULL', 'import', NULL, 'DF-02', false),
            (1, 1, 'DEMO-STOCK-PARTIAL', 'import', NULL, 'ST-03', false),
            (26, 1, 'STOCK-SUP-WIPER-4', 'import', NULL, 'DR-08', false),
            (25, 1, 'STOCK-SUP-TAPE-6', 'import', NULL, 'DR-05', false),
            (24, 1, 'STOCK-SUP-LABEL-500', 'import', NULL, 'DR-07', false),
            (23, 1, 'STOCK-SUP-GLOVE-M', 'import', NULL, 'DR-06', false),
            (22, 1, 'STOCK-HHC-TABLETS-30', 'import', NULL, 'DR-02', false),
            (21, 1, 'STOCK-HHC-STAIN-500', 'import', NULL, 'DR-04', false),
            (20, 1, 'STOCK-HHC-SOFT-1L', 'import', NULL, 'DR-03', false),
            (19, 1, 'STOCK-HHC-LAUNDRY-2L', 'import', NULL, 'DR-01', false),
            (18, 1, 'STOCK-GRC-TOMATO-500', 'import', NULL, 'DM-05', false),
            (17, 1, 'STOCK-GRC-TEA-100', 'import', NULL, 'DM-03', false),
            (16, 1, 'STOCK-GRC-SUGAR-1K', 'import', NULL, 'DF-06', false),
            (15, 1, 'STOCK-GRC-SALT-500', 'import', NULL, 'DF-08', false),
            (14, 1, 'STOCK-GRC-RICE-1K', 'import', NULL, 'DF-03', false),
            (13, 1, 'STOCK-GRC-PASTA-500', 'import', NULL, 'DF-04', false),
            (12, 1, 'STOCK-GRC-OIL-1L', 'import', NULL, 'DM-06', false),
            (11, 1, 'STOCK-GRC-NUTS-250', 'import', NULL, 'DM-07', false),
            (10, 1, 'STOCK-GRC-MUESLI-750', 'import', NULL, 'DF-07', false),
            (9, 1, 'STOCK-GRC-LENTIL-500', 'import', NULL, 'DF-09', false),
            (8, 1, 'STOCK-GRC-HONEY-400', 'import', NULL, 'DM-08', false),
            (7, 1, 'STOCK-GRC-FLOUR-1K', 'import', NULL, 'DF-05', false),
            (6, 1, 'STOCK-GRC-CRACKER-200', 'import', NULL, 'DM-02', false),
            (5, 1, 'STOCK-GRC-COFFEE-500', 'import', NULL, 'DM-01', false),
            (4, 1, 'STOCK-GRC-COCOA-250', 'import', NULL, 'DF-10', false),
            (3, 1, 'STOCK-GRC-BEAN-400', 'import', NULL, 'DM-04', false)
    ) THEN RAISE EXCEPTION 'Audited stock_movements rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM compat_groups) <> 2 OR EXISTS (
        SELECT id, warehouse_id, code, name FROM compat_groups
        EXCEPT VALUES
            (1, 1, 'DEMO-A', 'Dry Food'),
            (2, 1, 'DEMO-B', 'Laundry Detergents')
    ) THEN RAISE EXCEPTION 'Audited compat_groups rows changed: stop and re-audit'; END IF;
    IF (SELECT count(*) FROM compat_conflicts) <> 1
       OR NOT EXISTS (SELECT 1 FROM compat_conflicts WHERE warehouse_id=1 AND group_a_id=1 AND group_b_id=2)
       OR (SELECT count(*) FROM outbound_history) <> 661
       OR (SELECT count(*) FROM users) <> 4
       OR (SELECT count(*) FROM strategy_configs) <> 4 THEN
        RAISE EXCEPTION 'Reference/demand counts changed; stop and re-audit';
    END IF;
    IF EXISTS (SELECT 1 FROM classification_runs) OR EXISTS (SELECT 1 FROM product_classes)
       OR EXISTS (SELECT 1 FROM recommendations) OR EXISTS (SELECT 1 FROM recommendation_items)
       OR EXISTS (SELECT 1 FROM import_jobs) OR EXISTS (SELECT 1 FROM constraint_violations)
       OR EXISTS (SELECT 1 FROM experiments) OR EXISTS (SELECT 1 FROM scenarios)
       OR EXISTS (SELECT 1 FROM sim_runs) OR EXISTS (SELECT 1 FROM sim_operations)
       OR EXISTS (SELECT 1 FROM sim_run_metrics) THEN
        RAISE EXCEPTION 'Additional operational/research evidence exists; stop and re-audit';
    END IF;
    IF EXISTS (
        SELECT p.id,count(h.id),min(h.event_date),max(h.event_date),
               coalesce(sum(h.quantity),0),coalesce(sum(h.picks_count),0)
          FROM products p LEFT JOIN outbound_history h ON h.product_id=p.id
         GROUP BY p.id
        EXCEPT VALUES
            (1, 10, '2026-11-21'::date, '2026-11-30'::date, 3000, 3000),
            (2, 10, '2026-11-21'::date, '2026-11-30'::date, 2800, 2800),
            (3, 2, '2026-11-23'::date, '2026-11-28'::date, 2200, 2200),
            (4, 10, '2026-11-21'::date, '2026-11-30'::date, 600, 600),
            (5, 10, '2026-11-21'::date, '2026-11-30'::date, 500, 500),
            (6, 2, '2026-11-23'::date, '2026-11-28'::date, 400, 400),
            (7, 10, '2026-11-21'::date, '2026-11-30'::date, 200, 200),
            (8, 10, '2026-11-21'::date, '2026-11-30'::date, 200, 200),
            (9, 2, '2026-11-23'::date, '2026-11-28'::date, 100, 100),
            (21, 30, '2026-10-01'::date, '2026-10-30'::date, 1560, 780),
            (17, 5, '2026-10-02'::date, '2026-10-30'::date, 1848, 840),
            (18, 30, '2026-10-01'::date, '2026-10-30'::date, 1780, 890),
            (19, 30, '2026-10-01'::date, '2026-10-30'::date, 1980, 990),
            (12, 30, '2026-10-01'::date, '2026-10-30'::date, 4408, 2204),
            (25, 5, '2026-10-02'::date, '2026-10-30'::date, 748, 340),
            (16, 30, '2026-10-01'::date, '2026-10-30'::date, 2117, 1058),
            (14, 30, '2026-10-01'::date, '2026-10-30'::date, 3678, 1839),
            (24, 30, '2026-10-01'::date, '2026-10-30'::date, 876, 438),
            (23, 5, '2026-10-02'::date, '2026-10-30'::date, 968, 440),
            (11, 30, '2026-10-01'::date, '2026-10-30'::date, 6780, 3390),
            (10, 30, '2026-10-01'::date, '2026-10-30'::date, 7500, 3750),
            (15, 30, '2026-10-01'::date, '2026-10-30'::date, 3540, 1770),
            (13, 30, '2026-10-01'::date, '2026-10-30'::date, 5100, 2550),
            (20, 30, '2026-10-01'::date, '2026-10-30'::date, 1314, 657),
            (22, 30, '2026-10-01'::date, '2026-10-30'::date, 1168, 584),
            (26, 30, '2026-10-01'::date, '2026-10-30'::date, 1140, 570),
            (28, 30, '2026-10-01'::date, '2026-10-30'::date, 840, 420),
            (29, 5, '2026-10-02'::date, '2026-10-30'::date, 572, 260),
            (27, 30, '2026-10-01'::date, '2026-10-30'::date, 758, 379),
            (31, 30, '2026-10-01'::date, '2026-10-30'::date, 540, 270),
            (32, 5, '2026-10-02'::date, '2026-10-30'::date, 352, 160),
            (30, 30, '2026-10-01'::date, '2026-10-30'::date, 511, 255),
            (33, 30, '2026-10-01'::date, '2026-10-30'::date, 292, 146),
            (34, 0, NULL, NULL, 0, 0)
    ) THEN RAISE EXCEPTION 'Audited demand totals changed; stop and re-audit'; END IF;
    IF EXISTS (SELECT 1 FROM v_location_occupancy_drift) THEN
        RAISE EXCEPTION 'Original occupancy drift detected; stop and re-audit';
    END IF;
END;
$guard$;
\echo Audited source snapshot verified.
