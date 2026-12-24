-- Synthetic outbound history for ABC/XYZ development.
-- Period: 2026-08-23 through 2026-11-20 (90 days).
-- Existing history is preserved; only missing product/date rows with activity are inserted.
-- Days without activity are represented by missing dates and must be zero-filled in XYZ calculations.
BEGIN;

DO $$
DECLARE
    missing_skus text;
BEGIN
    SELECT string_agg(required.sku, ', ' ORDER BY required.sku)
    INTO missing_skus
    FROM (VALUES ('DEMO-001'), ('POSTMAN-001'), ('HC-PROD-A')) AS required(sku)
    WHERE NOT EXISTS (SELECT 1 FROM products p WHERE p.sku = required.sku);

    IF missing_skus IS NOT NULL THEN
        RAISE EXCEPTION 'Required demo SKU(s) not found: %', missing_skus;
    END IF;

    IF EXISTS (
        SELECT 1 FROM products
        WHERE sku IN ('DEMO-001', 'POSTMAN-001', 'HC-PROD-A')
        GROUP BY sku HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Duplicate demo SKUs across warehouses; select a specific warehouse before loading history';
    END IF;
END $$;

WITH demo_products AS (
    SELECT id AS product_id, sku
    FROM products
    WHERE sku IN ('DEMO-001', 'POSTMAN-001', 'HC-PROD-A')
), calendar AS (
    SELECT d::date AS event_date,
           (d::date - DATE '2026-08-23') AS day_index
    FROM generate_series(DATE '2026-08-23', DATE '2026-11-20', INTERVAL '1 day') AS d
), generated AS (
    SELECT p.product_id, c.event_date,
           CASE p.sku
               WHEN 'DEMO-001' THEN 45 + (c.day_index % 5)
               WHEN 'POSTMAN-001' THEN CASE (c.day_index % 6)
                    WHEN 0 THEN 5 WHEN 1 THEN 12 WHEN 2 THEN 19
                    WHEN 3 THEN 25 WHEN 4 THEN 32 ELSE 38 END
               WHEN 'HC-PROD-A' THEN CASE WHEN c.day_index % 10 = 0 THEN 15 ELSE 0 END
           END::integer AS quantity,
           CASE p.sku
               WHEN 'DEMO-001' THEN 18 + (c.day_index % 3)
               WHEN 'POSTMAN-001' THEN CASE (c.day_index % 6)
                    WHEN 0 THEN 2 WHEN 1 THEN 5 WHEN 2 THEN 8
                    WHEN 3 THEN 10 WHEN 4 THEN 13 ELSE 15 END
               WHEN 'HC-PROD-A' THEN CASE WHEN c.day_index % 10 = 0 THEN 3 ELSE 0 END
           END::integer AS picks_count
    FROM demo_products p CROSS JOIN calendar c
)
INSERT INTO outbound_history (product_id, event_date, quantity, picks_count)
SELECT g.product_id, g.event_date, g.quantity, g.picks_count
FROM generated g
WHERE (g.quantity > 0 OR g.picks_count > 0)
  AND NOT EXISTS (
    SELECT 1 FROM outbound_history h
    WHERE h.product_id = g.product_id AND h.event_date = g.event_date
);

COMMIT;

-- Verification: expected rows on an empty history: 90, 90, 9, 0 respectively.
-- The XYZ calculation must use all 90 calendar days, including absent rows as zero.
SELECT p.id AS product_id, p.sku,
       COUNT(h.id) FILTER (WHERE h.event_date BETWEEN DATE '2026-08-23' AND DATE '2026-11-20') AS history_days,
       COALESCE(SUM(h.quantity) FILTER (WHERE h.event_date BETWEEN DATE '2026-08-23' AND DATE '2026-11-20'), 0) AS total_quantity,
       COALESCE(SUM(h.picks_count) FILTER (WHERE h.event_date BETWEEN DATE '2026-08-23' AND DATE '2026-11-20'), 0) AS total_picks,
       MIN(h.event_date) AS first_event,
       MAX(h.event_date) AS last_event
FROM products p LEFT JOIN outbound_history h ON h.product_id = p.id
WHERE p.sku IN ('DEMO-001', 'POSTMAN-001', 'HC-PROD-A', 'HC-PROD-B')
GROUP BY p.id, p.sku
ORDER BY p.id;
