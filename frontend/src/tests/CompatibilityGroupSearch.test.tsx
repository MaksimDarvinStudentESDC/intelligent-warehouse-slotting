import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import ProductCatalogPage from '../pages/ProductCatalogPage';
import type { CatalogProduct, CompatibilityGroup } from '../services/productCatalogService';

const clients: QueryClient[] = [];
const savedProduct: CatalogProduct = {
  id: 21,
  warehouseId: 1,
  sku: 'OATS',
  name: 'Oats',
  lengthMm: 100,
  widthMm: 100,
  heightMm: 100,
  unitWeightKg: 1,
  unitVolumeDm3: 1,
  compatibilityGroupId: 9,
  shelfLifeDays: null,
  outboundFlow: 'PICKING',
  archived: false,
};
const warehouseGroups: Record<number, CompatibilityGroup[]> = {
  1: [
    { id: 9, code: 'FOOD', name: 'Food products' },
    { id: 10, code: 'CLEAN', name: 'Cleaning agents' },
    { id: 11, code: 'SAFE', name: '<img data-compat-test src="test">' },
  ],
  2: [{ id: 99, code: 'OTHER', name: 'Other warehouse group' }],
  3: [],
};
function fixture(options: { catalog?: CatalogProduct[]; failOnce?: boolean } = {}) {
  const writes: Record<string, unknown>[] = [];
  const reads: string[] = [];
  let failOnce = options.failOnce ?? false;
  const response = (data: unknown, status = 200) =>
    new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } });
  vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    const method = init?.method ?? 'GET';
    if (method === 'GET') {
      reads.push(url);
      if (url === '/api/products/catalog') return response(options.catalog ?? []);
      const warehouse = url.match(/^\/api\/warehouses\/(\d+)\/compatibility-groups$/);
      if (warehouse) {
        if (failOnce) {
          failOnce = false;
          return response({ message: 'Unavailable' }, 500);
        }
        return response(warehouseGroups[Number(warehouse[1])] ?? []);
      }
    }
    if (
      (method === 'POST' && url === '/api/products') ||
      (method === 'PUT' && url === '/api/products/21')
    ) {
      const details = JSON.parse(String(init?.body));
      writes.push(details);
      return response({ ...savedProduct, ...details }, method === 'POST' ? 201 : 200);
    }
    throw new Error(`Unexpected request: ${method} ${url}`);
  });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  clients.push(client);
  const view = render(
    <QueryClientProvider client={client}>
      <ProductCatalogPage />
    </QueryClientProvider>,
  );
  return { writes, reads, ...view };
}
afterEach(() => {
  cleanup();
  clients.splice(0).forEach((client) => client.clear());
  vi.unstubAllGlobals();
});

const groupField = () =>
  screen.getByRole('combobox', { name: 'Compatibility group' }) as HTMLInputElement;
const fill = (name: string, value: string) =>
  fireEvent.change(screen.getByLabelText(name, { exact: true }), { target: { value } });
const createButton = () =>
  screen.getByRole('button', { name: 'Create product' }) as HTMLButtonElement;
async function createForm(warehouse = '1') {
  fireEvent.click(screen.getByRole('button', { name: 'Add product' }));
  fill('Warehouse ID', warehouse);
  fill('SKU', 'OATS');
  fill('Product name', 'Oats');
  fill('Length (mm)', '100');
  fill('Width (mm)', '100');
  fill('Height (mm)', '100');
  fill('Unit weight (kg)', '1');
  await waitFor(() => expect(groupField().disabled).toBe(false));
}
async function selectFood() {
  fireEvent.change(groupField(), { target: { value: 'fOo' } });
  fireEvent.click(await screen.findByRole('option', { name: 'FOOD — Food products' }));
}

it('searches group code and name case-insensitively and submits only the selected ID', async () => {
  const { writes, reads } = fixture();
  await createForm();
  fireEvent.change(groupField(), { target: { value: 'aGeN' } });
  expect(
    within(screen.getByRole('listbox', { name: 'Matching compatibility groups' })).getAllByRole(
      'option',
    ).length,
  ).toBe(1);
  expect(screen.getByRole('option', { name: 'CLEAN — Cleaning agents' })).toBeTruthy();
  await selectFood();
  expect(groupField().value).toBe('FOOD — Food products');
  expect(reads.filter((url) => url.includes('compatibility-groups')).length).toBe(1);
  fireEvent.click(createButton());
  await waitFor(() => expect(writes.length).toBe(1));
  expect(writes[0].compatibilityGroupId).toBe(9);
});

it('preserves the saved group when editing and supports keyboard selection', async () => {
  const { writes } = fixture({ catalog: [savedProduct] });
  fireEvent.click(await screen.findByRole('button', { name: 'Edit OATS' }));
  await waitFor(() => expect(groupField().value).toBe('FOOD — Food products'));
  fireEvent.change(groupField(), { target: { value: 'clean' } });
  fireEvent.keyDown(groupField(), { key: 'ArrowDown' });
  expect(groupField().getAttribute('aria-activedescendant')).toBe('compatibility-group-option-10');
  fireEvent.keyDown(groupField(), { key: 'Enter' });
  expect(groupField().value).toBe('CLEAN — Cleaning agents');
  expect(writes.length).toBe(0);
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
  await waitFor(() => expect(writes.length).toBe(1));
  expect(writes[0].compatibilityGroupId).toBe(10);
});

it('does not silently clear the saved group when free text has no match', async () => {
  const { writes } = fixture({ catalog: [savedProduct] });
  fireEvent.click(await screen.findByRole('button', { name: 'Edit OATS' }));
  await waitFor(() => expect(groupField().value).toBe('FOOD — Food products'));
  fireEvent.change(groupField(), { target: { value: 'does not exist' } });
  expect(screen.getByText('No matching compatibility groups.')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
  expect(
    screen.getByText('Select a matching compatibility group or clear the field.'),
  ).toBeTruthy();
  expect(writes.length).toBe(0);
  fireEvent.click(screen.getByRole('button', { name: 'Clear compatibility group' }));
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
  await waitFor(() => expect(writes.length).toBe(1));
  expect(writes[0].compatibilityGroupId).toBe(null);
});

it('resets the selection when the warehouse changes and uses only the new warehouse groups', async () => {
  const { writes } = fixture();
  await createForm();
  await selectFood();
  fill('Warehouse ID', '2');
  await waitFor(() => expect(groupField().disabled).toBe(false));
  expect(groupField().value).toBe('');
  fireEvent.focus(groupField());
  expect(
    within(screen.getByRole('listbox', { name: 'Matching compatibility groups' })).getAllByRole(
      'option',
    ).length,
  ).toBe(1);
  fireEvent.click(screen.getByRole('option', { name: 'OTHER — Other warehouse group' }));
  fireEvent.click(createButton());
  await waitFor(() => expect(writes.length).toBe(1));
  expect(writes[0].warehouseId).toBe(2);
  expect(writes[0].compatibilityGroupId).toBe(99);
});

it('allows creation without a group when the warehouse has no groups', async () => {
  const { writes } = fixture();
  await createForm('3');
  fireEvent.focus(groupField());
  expect(screen.getByText('No compatibility groups in this warehouse.')).toBeTruthy();
  fireEvent.click(createButton());
  await waitFor(() => expect(writes.length).toBe(1));
  expect(writes[0].compatibilityGroupId).toBe(null);
});

it('blocks saving after a failed group lookup and lets the user retry', async () => {
  const { writes } = fixture({ failOnce: true });
  fireEvent.click(screen.getByRole('button', { name: 'Add product' }));
  fill('Warehouse ID', '1');
  expect(await screen.findByText('Unable to load compatibility groups.')).toBeTruthy();
  expect(createButton().disabled).toBe(true);
  expect(writes.length).toBe(0);
  fireEvent.click(screen.getByRole('button', { name: 'Retry loading groups' }));
  await waitFor(() => expect(groupField().disabled).toBe(false));
  expect(createButton().disabled).toBe(false);
});

it('renders compatibility group names as inert text', async () => {
  const { container } = fixture();
  await createForm();
  fireEvent.change(groupField(), { target: { value: 'SAFE' } });
  expect(
    screen.getByRole('option', { name: 'SAFE — <img data-compat-test src="test">' }),
  ).toBeTruthy();
  expect(container.querySelector('[data-compat-test]')).toBe(null);
});

it('does not silently drop a saved group that no longer appears in the lookup', async () => {
  const { writes } = fixture({ catalog: [{ ...savedProduct, compatibilityGroupId: 12345 }] });
  fireEvent.click(await screen.findByRole('button', { name: 'Edit OATS' }));
  expect(
    await screen.findByText(
      'The saved compatibility group is unavailable. Select another group or clear it.',
    ),
  ).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
  expect(writes.length).toBe(0);
  await selectFood();
  fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
  await waitFor(() => expect(writes.length).toBe(1));
  expect(writes[0].compatibilityGroupId).toBe(9);
});
