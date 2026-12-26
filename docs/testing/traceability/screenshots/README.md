# Source screenshot index

These are the supplied UI/DevTools/Swagger screenshots, copied as original WebP files without modifying their pixels. The names identify the associated scenario, and the original uploaded name and SHA-256 are retained in the CSV. HTTP bodies recorded in the protocol text are not represented as additional original captures. Credentials, token prompts and unnecessary authentication request headers are excluded.

## M01

- [M01-auth-me-status.webp](M01-auth-me-status.webp) — GET /api/auth/me HTTP 200.
- [M01-auth-me-response.webp](M01-auth-me-response.webp) — Operator identity response (demo data, no token).

## M02

- [M02-registration-status.webp](M02-registration-status.webp) — POST /api/batches HTTP 201.
- [M02-registration-payload.webp](M02-registration-payload.webp) — Registration payload.
- [M02-edited-batch-ui.webp](M02-edited-batch-ui.webp) — Same batch code with quantity 2.
- [M02-edited-batch-response.webp](M02-edited-batch-response.webp) — Batch 49, quantity 2, awaiting putaway response.
- [M02-editing-status.webp](M02-editing-status.webp) — PUT /api/batches/49 HTTP 200.
- [M02-editing-payload.webp](M02-editing-payload.webp) — Editing payload, quantity 2.
- [M02-recommendation-status.webp](M02-recommendation-status.webp) — Recommendation HTTP 200.

## M03

- [M03-b1-status.webp](M03-b1-status.webp) — Nearest feasible HTTP 200.
- [M03-b1-preview.webp](M03-b1-preview.webp) — Nearest feasible response preview.
- [M03-b1-ranking.webp](M03-b1-ranking.webp) — B1 ranking and receiving distance.
- [M03-b2-status.webp](M03-b2-status.webp) — Pick-frequency request HTTP 200.
- [M03-b2-ranking.webp](M03-b2-ranking.webp) — B2 ranking and picking distance fallback.
- [M03-w1-status.webp](M03-w1-status.webp) — Weighted-score request HTTP 200.

## M04

- [M04-topn-zero-ui.webp](M04-topn-zero-ui.webp) — Swagger client-side validation for 0.
- [M04-topn-101-ui.webp](M04-topn-101-ui.webp) — Swagger client-side validation for 101.

## M05

- [M05-location-before.webp](M05-location-before.webp) — ST-01 before successful placement.
- [M05-location-status.webp](M05-location-status.webp) — Location list HTTP 200.
- [M05-fresh-recommendation.webp](M05-fresh-recommendation.webp) — Weighted score ranking and free/projected capacity.
- [M05-placement-status.webp](M05-placement-status.webp) — Placement confirmation HTTP 201.
- [M05-placement-receipt.webp](M05-placement-receipt.webp) — Batch 49, movement 28, placed.
- [M05-location-after.webp](M05-location-after.webp) — ST-01 42 occupied, 58 free.
- [M05-movement-audit.webp](M05-movement-audit.webp) — Movement 28, matching batch and location.

## M06

- [M06-batch-a-recommendation.webp](M06-batch-a-recommendation.webp) — Batch 50 initial selected recommendation.
- [M06-batch-b-recommendation.webp](M06-batch-b-recommendation.webp) — Batch 51 initial selected recommendation.
- [M06-batch-b-placed.webp](M06-batch-b-placed.webp) — Movement 29, batch 51 placed.
- [M06-stale-warning.webp](M06-stale-warning.webp) — Recommendations outdated and refreshed.
- [M06-movement-history.webp](M06-movement-history.webp) — Latest movements 29 and 28.
- [M06-location-after.webp](M06-location-after.webp) — ST-01 occupied 45, free 55.
- [M06-batch-a-awaiting.webp](M06-batch-a-awaiting.webp) — Batch A remains in awaiting putaway.
- [M06-movement-history-followup.webp](M06-movement-history-followup.webp) — Follow-up movement history.

## M07

- [M07-location-before.webp](M07-location-before.webp) — ST-01 before duplicate attempt.
- [M07-movement-history-before.webp](M07-movement-history-before.webp) — 29 warehouse movements before attempt.
- [M07-duplicate-conflict.webp](M07-duplicate-conflict.webp) — Swagger actual HTTP 409 with BATCH_NOT_AWAITING_PUTAWAY.
- [M07-location-after.webp](M07-location-after.webp) — ST-01 45 occupied / 55 free after duplicate attempt.
- [M07-movement-history-after.webp](M07-movement-history-after.webp) — 29 warehouse movements after attempt.

