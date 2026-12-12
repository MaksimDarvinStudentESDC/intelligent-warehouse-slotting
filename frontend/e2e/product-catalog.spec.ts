import { expect, test } from '@playwright/test';
import { signIn } from './auth-helper';

test('planner edits and archives an active product', async ({ page }) => {
  let product = {
    id: 12,
    warehouseId: 1,
    sku: 'SKU-CATALOG-1',
    name: 'Original product name',
    lengthMm: 100,
    widthMm: 100,
    heightMm: 100,
    unitWeightKg: 1,
    unitVolumeDm3: 1,
    compatibilityGroupId: null,
    shelfLifeDays: null,
    outboundFlow: 'PICKING',
    archived: false,
  };

  await page.route('**/api/products/catalog', (route) =>
    route.fulfill({ json: product.archived ? [] : [product] }),
  );
  await page.route('**/api/products/12', async (route) => {
    expect(route.request().method()).toBe('PUT');
    const update = route.request().postDataJSON();
    expect(update).toMatchObject({
      sku: 'SKU-CATALOG-1',
      name: 'Updated product name',
      lengthMm: 200,
      widthMm: 100,
      heightMm: 100,
      unitWeightKg: 1,
      outboundFlow: 'PICKING',
      compatibilityGroupId: null,
      shelfLifeDays: null,
    });
    expect(update).not.toHaveProperty('warehouseId');
    product = { ...product, ...update, unitVolumeDm3: 2 };
    await route.fulfill({ json: product });
  });
  let archives = 0;
  await page.route('**/api/products/12/archive', async (route) => {
    expect(route.request().method()).toBe('POST');
    archives++;
    product = { ...product, archived: true };
    await route.fulfill({ json: product });
  });

  await signIn(page, '/products', 'planner');
  await page.getByRole('button', { name: 'Edit SKU-CATALOG-1' }).click();
  await expect(page.getByLabel('Product name')).toHaveValue('Original product name');
  await page.getByLabel('Product name').fill('Updated product name');
  await page.getByLabel('Length (mm)').fill('200');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByText('SKU-CATALOG-1 saved.')).toBeVisible();
  await expect(page.getByText('Updated product name')).toBeVisible();

  await page.getByRole('button', { name: 'Archive SKU-CATALOG-1' }).click();
  await page.getByRole('button', { name: 'Cancel' }).click();
  expect(archives).toBe(0);
  await page.getByRole('button', { name: 'Archive SKU-CATALOG-1' }).click();
  await page.getByRole('button', { name: 'Confirm archive' }).click();
  await expect(page.getByText('SKU-CATALOG-1 archived.')).toBeVisible();
  await expect(page.getByText('No active products.')).toBeVisible();
  expect(archives).toBe(1);
});

test('operator cannot open the product catalog', async ({ page }) => {
  await signIn(page);
  await page.evaluate(() => history.pushState({}, '', '/products'));
  await page.evaluate(() => window.dispatchEvent(new PopStateEvent('popstate')));
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Products', exact: true })).toHaveCount(0);
});
