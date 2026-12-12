import { signIn } from './auth-helper';
import { expect, test } from '@playwright/test';

test('resumes an awaiting batch after reload and removes it after placement', async ({ page }) => {
  let batchCreations = 0;
  let recommendationRequested = false;

  let placementRequests = 0;
  const batch = {
    id: 42,
    batchCode: 'E2E-BATCH-001',
    quantity: 5,
    volumeDm3: 10,
    weightKg: 5,
    receivingDate: '2026-11-22',
    expiryDate: null,
  };
  await page.route('**/api/warehouses/1/batches', (route) =>
    route.fulfill({
      json: [
        { ...batch, id: 41, batchCode: 'ALREADY-PLACED', status: 'PLACED' },
        ...(batchCreations
          ? [{ ...batch, status: placementRequests ? 'PLACED' : 'AWAITING_PUTAWAY' }]
          : []),
      ],
    }),
  );

  await page.route('**/api/batches', async (route) => {
    if (route.request().method() !== 'POST') return route.fallback();
    const body = route.request().postDataJSON();
    expect(body).toMatchObject({
      productId: 1,
      batchCode: 'E2E-BATCH-001',
      quantity: 5,
    });
    batchCreations++;
    await route.fulfill({
      status: 201,
      contentType: 'application/json',
      json: { ...batch, status: 'AWAITING_PUTAWAY' },
    });
  });

  await page.route('**/api/recommendations/batches/42*', async (route) => {
    expect(new URL(route.request().url()).searchParams.get('strategy')).toBe('weighted_score');
    recommendationRequested = true;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        batchId: 42,
        strategy: 'weighted_score',
        feasibleCount: 1,
        recommendations: [
          {
            rank: 1,
            locationVersion: 0,
            locationId: 12,
            locationCode: 'ST-12',
            distanceMeters: 18.5,
            explanation: 'Compatible location with available capacity',
            scoreBreakdown: null,
          },
        ],
      }),
    });
  });

  await page.route('**/api/placements/confirm', async (route) => {
    expect(route.request().method()).toBe('POST');
    expect(route.request().postDataJSON()).toEqual({
      batchId: 42,
      locationId: 12,
      locationVersion: 0,
      strategy: 'weighted_score',
      recommendedLocationId: 12,
    });
    placementRequests++;
    await route.fulfill({
      status: 201,
      json: {
        movementId: 1,
        batchId: 42,
        locationId: 12,
        locationCode: 'ST-12',
        status: 'placed',
        occupiedVolumeDm3: 10,
        occupiedWeightKg: 5,
        placedAt: '2026-11-25T19:08:34Z',
      },
    });
  });
  await page.route('**/api/products', (route) =>
    route.fulfill({ json: [{ id: 1, sku: 'SKU-1', name: 'Test product' }] }),
  );
  await signIn(page, '/receive');
  await page.getByLabel('Product *', { exact: true }).selectOption('1');
  await page.getByLabel('Batch code *').fill('E2E-BATCH-001');
  await page.getByLabel('Quantity *').fill('5');
  await page.getByRole('button', { name: 'Get recommendation' }).click();

  await expect(page.getByText(/Batch #42 registered/)).toBeVisible();
  await expect(page.getByText('ST-12')).toBeVisible();
  await expect(page.getByText('Best match')).toBeVisible();
  expect(batchCreations).toBe(1);
  expect(recommendationRequested).toBe(true);

  await page.reload();
  await expect(page).toHaveURL(/\/receive$/);
  const resume = page.getByRole('button', { name: 'Continue putaway for E2E-BATCH-001' });
  await expect(resume).toBeVisible();
  await expect(page.getByText('ALREADY-PLACED')).toHaveCount(0);
  recommendationRequested = false;
  await resume.click();
  await expect(page.getByText('ST-12')).toBeVisible();
  expect(recommendationRequested).toBe(true);
  expect(batchCreations).toBe(1);
  await page.getByRole('button', { name: 'Confirm placement' }).click();
  await expect(page.getByRole('button', { name: 'Placement confirmed' })).toBeDisabled();
  expect(placementRequests).toBe(1);
  await expect(page.getByText('No batches awaiting putaway.')).toBeVisible();
  expect(batchCreations).toBe(1);
});
