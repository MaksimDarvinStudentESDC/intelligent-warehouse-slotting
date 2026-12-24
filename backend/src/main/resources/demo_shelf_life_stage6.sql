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
    p.warehouse_id,
    p.id,
    s.batch_code,
    20,
    60.000,
    30.000,
    CURRENT_DATE,
    CURRENT_DATE + s.remaining_days,
    'awaiting_putaway'::batch_status
FROM public.products p
         CROSS JOIN (
    VALUES
        ('DEMO-SHELF-LONG',     180),
        ('DEMO-SHELF-BOUNDARY',  30),
        ('DEMO-SHELF-MEDIUM',    15),
        ('DEMO-SHELF-LOW',        5),
        ('DEMO-SHELF-CRITICAL',   1)
) AS s(batch_code, remaining_days)
WHERE p.sku = 'DEMO-AX'
  AND p.warehouse_id = 1
  AND NOT EXISTS (
    SELECT 1
    FROM public.batches b
    WHERE b.warehouse_id = p.warehouse_id
      AND b.batch_code = s.batch_code
);

COMMIT;