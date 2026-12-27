-- Baseline checks for the fresh cleaned clone, before any UI changes.
-- Included in the same transaction as the load.
DO $verify$
BEGIN
    IF current_database() <> 'warehouse_slotting_defense_clean' THEN
        RAISE EXCEPTION 'Wrong database for clean validation';
    END IF;
    IF (SELECT count(*) FROM warehouses) <> 1
        OR NOT EXISTS (SELECT 1 FROM warehouses WHERE id=1 AND name='Central Distribution Warehouse' AND kind='live')
        OR (SELECT count(*) FROM zones) <> 7
        OR (SELECT count(*) FROM locations WHERE is_active) <> 42
        OR (SELECT count(*) FROM locations) <> 42
        OR (SELECT count(*) FROM products WHERE NOT is_archived) <> 33
        OR (SELECT count(*) FROM products) <> 33
        OR (SELECT count(*) FROM batches) <> 41
        OR (SELECT count(*) FROM batches WHERE status='placed') <> 26
        OR (SELECT count(*) FROM batches WHERE status='awaiting_putaway') <> 15
        OR (SELECT count(*) FROM stock_movements) <> 26
        OR (SELECT count(*) FROM stock_movements WHERE movement_type='import') <> 26
        OR (SELECT count(*) FROM compat_groups) <> 2
        OR (SELECT count(*) FROM compat_conflicts) <> 1
        OR (SELECT count(*) FROM users) <> 4
        OR (SELECT count(*) FROM strategy_configs) <> 4 THEN
        RAISE EXCEPTION 'Unexpected clean baseline counts';
    END IF;
    IF EXISTS (SELECT 1 FROM products WHERE sku !~ '^(GRC|HHC|SUP)-')
        OR EXISTS (SELECT 1 FROM batches WHERE batch_code !~ '^(STOCK|IN)-')
        OR EXISTS (SELECT 1 FROM zones WHERE code LIKE 'DEMO-%')
        OR EXISTS (SELECT 1 FROM compat_groups WHERE code LIKE 'DEMO-%')
        OR (SELECT count(*) FROM products WHERE compat_group_id=1) <> 24
        OR (SELECT count(*) FROM products WHERE compat_group_id=2) <> 5
        OR (SELECT count(*) FROM products WHERE compat_group_id IS NULL) <> 4 THEN
        RAISE EXCEPTION 'Fixture labels or compatibility assignment not cleaned';
    END IF;
    IF EXISTS (SELECT 1 FROM v_location_occupancy_drift)
        OR EXISTS (SELECT 1 FROM v_warehouses_missing_special_zones)
        OR EXISTS (SELECT 1 FROM batches b JOIN products p ON p.id=b.product_id
                    WHERE b.volume_dm3<>round(b.quantity*p.unit_volume_dm3,3)
                       OR b.weight_kg<>round(b.quantity*p.unit_weight_kg,3))
        OR EXISTS (SELECT 1 FROM batches b JOIN locations l ON l.id=b.current_location_id
                    JOIN products p ON p.id=b.product_id WHERE b.status='placed' AND
                    (NOT l.is_active OR p.length_mm>l.max_length_mm OR p.width_mm>l.max_width_mm OR p.height_mm>l.max_height_mm))
        OR EXISTS (SELECT 1 FROM batches a JOIN batches b ON a.id<b.id AND a.current_location_id=b.current_location_id
                    JOIN products p ON p.id=a.product_id JOIN products q ON q.id=b.product_id
                    JOIN compat_conflicts c ON c.warehouse_id=a.warehouse_id
                    AND c.group_a_id=least(p.compat_group_id,q.compat_group_id)
                    AND c.group_b_id=greatest(p.compat_group_id,q.compat_group_id)
                    WHERE a.status='placed' AND b.status='placed' AND p.compat_group_id IS NOT NULL AND q.compat_group_id IS NOT NULL)
        OR EXISTS (SELECT 1 FROM batches b WHERE b.status='placed' AND
                    (SELECT count(*) FROM stock_movements m WHERE m.batch_id=b.id
                    AND m.to_location_id=b.current_location_id AND m.movement_type='import')<>1)
        OR EXISTS (SELECT 1 FROM stock_movements m JOIN batches b ON b.id=m.batch_id WHERE b.status<>'placed') THEN
        RAISE EXCEPTION 'Physical or movement invariants failed';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM locations WHERE code='DF-02' AND occupied_volume_dm3=volume_capacity_dm3
                    AND occupied_volume_dm3=150 AND occupied_weight_kg=75)
        OR NOT EXISTS (SELECT 1 FROM locations WHERE code='ST-03' AND occupied_volume_dm3=60 AND occupied_weight_kg=30)
        OR NOT EXISTS (SELECT 1 FROM locations WHERE code='ST-01' AND occupied_volume_dm3=0 AND occupied_weight_kg=0)
        OR (SELECT sum(occupied_volume_dm3) FROM locations)<>2836.007 THEN
        RAISE EXCEPTION 'Expected storage demonstration cases changed';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM batches WHERE id=40 AND product_id=1 AND quantity=12
        AND status='awaiting_putaway' AND receiving_date=CURRENT_DATE AND expiry_date=CURRENT_DATE+5)
        OR NOT EXISTS (SELECT 1 FROM batches WHERE id=41 AND product_id=1 AND quantity=12
        AND status='awaiting_putaway' AND receiving_date=CURRENT_DATE AND expiry_date=CURRENT_DATE+90)
        OR EXISTS (SELECT 1 FROM batches WHERE expiry_date<=CURRENT_DATE) THEN
        RAISE EXCEPTION 'Expiry demonstration cases invalid (or original lots have expired; review dates)';
    END IF;
    IF (SELECT count(DISTINCT product_id) FROM outbound_history)<>33
        OR (SELECT min(event_date) FROM outbound_history)<>CURRENT_DATE-90
        OR (SELECT max(event_date) FROM outbound_history)<>CURRENT_DATE-1
        OR EXISTS (SELECT 1 FROM outbound_history WHERE quantity<=picks_count OR picks_count<=0)
        OR (SELECT count(*) FROM outbound_history) <> 2454 THEN
        RAISE EXCEPTION 'Demand history validation failed';
    END IF;
END;
$verify$;

SELECT current_database() AS database_name, CURRENT_DATE AS dataset_date,
    (SELECT count(*) FROM products) AS products,
    (SELECT count(*) FROM batches WHERE status='placed') AS placed,
    (SELECT count(*) FROM batches WHERE status='awaiting_putaway') AS awaiting,
    (SELECT count(*) FROM stock_movements) AS movements,
    (SELECT count(*) FROM locations) AS locations,
    (SELECT count(*) FROM outbound_history) AS history_rows,
    (SELECT count(*) FROM v_location_occupancy_drift) AS occupancy_drift;
SELECT min(event_date) AS classification_from, max(event_date) AS classification_to,
       sum(quantity) AS synthetic_units,sum(picks_count) AS synthetic_picks FROM outbound_history;
SELECT code, occupied_volume_dm3, volume_capacity_dm3, occupied_weight_kg, max_weight_kg
FROM locations WHERE code IN ('DF-02','ST-03','ST-01') ORDER BY code;
SELECT batch_code,quantity,volume_dm3,weight_kg,receiving_date,expiry_date,
       expiry_date-CURRENT_DATE AS remaining_days FROM batches WHERE id IN (40,41) ORDER BY id;
SELECT sum(occupied_volume_dm3) AS occupied_dm3,sum(volume_capacity_dm3) AS capacity_dm3,
    round(100*sum(occupied_volume_dm3)/sum(volume_capacity_dm3),2) AS utilization_pct,
    count(*) FILTER (WHERE occupied_volume_dm3=0) AS empty_locations FROM locations;
\echo CLEAN_BASELINE_VALIDATION_PASSED
