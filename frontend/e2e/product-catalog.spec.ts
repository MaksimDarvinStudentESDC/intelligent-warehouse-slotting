import { expect, test } from '@playwright/test';
import { signIn } from './auth-helper';

test('planner creates a product, corrects a duplicate SKU and changes its group', async ({
  page,
}) => {
  let catalog: Record<string, unknown>[] = [];
  await page.route('**/api/warehouses/1/compatibility-groups', (route) =>
    route.fulfill({
      json: [
        { id: 9, code: 'FOOD', name: 'Food products' },
        { id: 10, code: 'GENERAL', name: 'General goods' },
      ],
    }),
  );
  await page.route('**/api/products/catalog', (route) => route.fulfill({ json: catalog }));
  await page.route('**/api/products', async (route) => {
    const data = route.request().postDataJSON();
    expect(route.request().method()).toBe('POST');
    if (data.sku === 'TAKEN') {
      await route.fulfill({ status: 409, json: { message: 'SKU already exists in warehouse' } });
      return;
    }
    expect(data).toEqual({
      warehouseId: 1,
      sku: 'OAT-2',
      name: 'Oats',
      lengthMm: 250,
      widthMm: 150,
      heightMm: 300,
      unitWeightKg: 2,
      compatibilityGroupId: 9,
      shelfLifeDays: null,
      outboundFlow: 'PICKING',
    });
    const saved = { id: 24, sku: data.sku, name: data.name, unitWeightKg: 2, unitVolumeDm3: 11.25 };
    catalog = [{ ...data, ...saved, archived: false }];
    await route.fulfill({ status: 201, json: saved });
  });
  await page.route('**/api/products/24', async (route) => {
    const data = route.request().postDataJSON();
    expect(route.request().method()).toBe('PUT');
    expect(data).not.toHaveProperty('warehouseId');
    expect(data.compatibilityGroupId).toBe(10);
    catalog = [{ ...catalog[0], ...data }];
    await route.fulfill({ json: catalog[0] });
  });
  await signIn(page, '/products', 'planner');
  await page.getByRole('button', { name: 'Add product' }).click();
  await page.getByLabel('Warehouse ID').fill('1');
  for (const [label, value] of Object.entries({
    SKU: 'TAKEN',
    'Product name': 'Oats',
    'Length (mm)': '250',
    'Width (mm)': '150',
    'Height (mm)': '300',
    'Unit weight (kg)': '2',
  })) {
    await page.getByLabel(label, { exact: true }).fill(value);
  }
  await expect(page.getByText('Unit volume (dm³): 11.25')).toBeVisible();
  const group = page.getByRole('combobox', { name: 'Compatibility group', exact: true });
  await expect(group).toBeEnabled();
  await group.fill('food');
  await page.getByRole('option', { name: 'FOOD — Food products' }).click();
  await page.getByRole('button', { name: 'Create product' }).click();
  await expect(page.getByText('SKU already exists in warehouse')).toBeVisible();
  await expect(group).toHaveValue('FOOD — Food products');
  await page.getByLabel('SKU', { exact: true }).fill('OAT-2');
  await page.getByRole('button', { name: 'Create product' }).click();
  await expect(page.getByText('OAT-2 created.')).toBeVisible();
  await page.getByRole('button', { name: 'Edit OAT-2' }).click();
  await expect(group).toHaveValue('FOOD — Food products');
  await expect(page.getByLabel('Warehouse ID')).toHaveCount(0);
  await group.fill('goods');
  await group.press('ArrowDown');
  await group.press('Enter');
  await expect(group).toHaveValue('GENERAL — General goods');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByText('OAT-2 saved.')).toBeVisible();
});

test('planner edits and archives an active product', async ({ page }) => {
  await page.route('**/api/warehouses/1/compatibility-groups', (route) =>
    route.fulfill({ json: [] }),
  );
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
