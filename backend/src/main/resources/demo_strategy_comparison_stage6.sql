BEGIN;

INSERT INTO public.batches (
    warehouse_id,
    product_id,
    batch_code,
    quantity,
    volume_dm3,
    weight_kg,
    receiving_date,
    expiry_date,
    status
)
SELECT
    1,
    p.id,
    'DEMO-COMPARE-' || REPLACE(p.sku, 'DEMO-', ''),
    20,
    60.000,
    30.000,
    CURRENT_DATE,
    CURRENT_DATE + 180,
    'awaiting_putaway'::batch_status
FROM public.products p
WHERE p.id BETWEEN 6 AND 14
  AND NOT EXISTS (
    SELECT 1
    FROM public.batches b
    WHERE b.warehouse_id = 1
      AND b.batch_code =
          'DEMO-COMPARE-' || REPLACE(p.sku, 'DEMO-', '')
);

COMMIT;