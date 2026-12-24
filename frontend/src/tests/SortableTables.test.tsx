import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import ExperimentResultsTable from '../components/ExperimentResultsTable';
import { AuthProvider } from '../context/AuthContext';
import ClassificationPage from '../pages/ClassificationPage';
import LocationsPage from '../pages/LocationsPage';
import ProductCatalogPage from '../pages/ProductCatalogPage';
import ProductImportPage from '../pages/ProductImportPage';
import ReceiveBatchPage from '../pages/ReceiveBatchPage';
import UserAdministrationPage from '../pages/UserAdministrationPage';
import type { Observation } from '../types/experiment';
import { sortRows } from '../utils/tableSort';

const clients: QueryClient[] = [];

function mount(component: ReactNode) {
  sessionStorage.clear();
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  clients.push(client);
  render(
    <QueryClientProvider client={client}>
      <AuthProvider>{component}</AuthProvider>
    </QueryClientProvider>,
  );
}

function mockApi(routes: Record<string, unknown>) {
  const calls: string[] = [];
  vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${String(input)}`;
    calls.push(key);
    if (!Object.prototype.hasOwnProperty.call(routes, key))
      throw new Error(`Unexpected request: ${key}`);
    return new Response(JSON.stringify(routes[key]), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  return calls;
}

afterEach(() => {
  cleanup();
  clients.splice(0).forEach((client) => client.clear());
  sessionStorage.clear();
  vi.unstubAllGlobals();
});

function rowHeaders(region: HTMLElement) {
  return within(region)
    .getAllByRole('rowheader')
    .map((cell) => cell.textContent);
}

function clickSort(region: HTMLElement, name: string, direction: 'ascending' | 'descending') {
  const header = within(region).getByRole('columnheader', { name });
  fireEvent.click(within(header).getByRole('button', { name }));
  expect(header.getAttribute('aria-sort')).toBe(direction);
  expect(
    within(region)
      .getAllByRole('columnheader')
      .filter((h) => h.hasAttribute('aria-sort')).length,
  ).toBe(1);
}

it('sorts a copy of the input, compares numbers naturally and keeps missing values last', () => {
  const rows = [
    { id: 1, value: null },
    { id: 2, value: 10 },
    { id: 3, value: 2 },
    { id: 4, value: Number.NaN },
    { id: 5, value: 0 },
  ];
  expect(
    sortRows(rows, { key: 'value', descending: false }, (row) => row.value).map((row) => row.id),
  ).toEqual([5, 3, 2, 1, 4]);
  expect(
    sortRows(rows, { key: 'value', descending: true }, (row) => row.value).map((row) => row.id),
  ).toEqual([2, 3, 5, 1, 4]);
  expect(rows.map((row) => row.id)).toEqual([1, 2, 3, 4, 5]);
});

it('sorts the catalog by SKU and name without losing its search or actions', async () => {
  const common = {
    warehouseId: 1,
    lengthMm: 10,
    widthMm: 10,
    heightMm: 10,
    unitVolumeDm3: 0.001,
    unitWeightKg: 1,
    compatibilityGroupId: null,
    shelfLifeDays: null,
    outboundFlow: 'PICKING',
    archived: false,
  };
  const calls = mockApi({
    'GET /api/warehouses/1/compatibility-groups': [],
    'GET /api/products/catalog': [
      { ...common, id: 1, sku: 'SKU-10', name: 'Tea A' },
      { ...common, id: 2, sku: 'SKU-2', name: 'Tea Z' },
      { ...common, id: 3, sku: 'SKU-1', name: 'Coffee' },
    ],
  });
  mount(<ProductCatalogPage />);
  const region = await screen.findByRole('region', { name: 'Active products' });
  expect(rowHeaders(region)).toEqual(['SKU-1', 'SKU-2', 'SKU-10']);
  clickSort(region, 'SKU', 'descending');
  expect(rowHeaders(region)).toEqual(['SKU-10', 'SKU-2', 'SKU-1']);
  clickSort(region, 'Product', 'ascending');
  expect(rowHeaders(region)).toEqual(['SKU-1', 'SKU-10', 'SKU-2']);
  fireEvent.change(screen.getByLabelText('Search products'), { target: { value: 'Tea' } });
  expect(rowHeaders(region)).toEqual(['SKU-10', 'SKU-2']);
  fireEvent.click(within(region).getByRole('button', { name: 'Edit SKU-2' }));
  expect((screen.getByLabelText('SKU') as HTMLInputElement).value).toBe('SKU-2');
  expect(calls).toEqual([
    'GET /api/products/catalog',
    'GET /api/warehouses/1/compatibility-groups',
  ]);
});

it('sorts user accounts by displayed name, role and status without changing actions', async () => {
  const calls = mockApi({
    'GET /api/admin/users': [
      { id: 1, login: 'user10', fullName: 'Anna', role: 'planner', active: true },
      { id: 2, login: 'user2', fullName: 'Zoe', role: 'admin', active: false },
      { id: 3, login: 'user1', fullName: 'Bob', role: 'operator', active: true },
    ],
  });
  mount(<UserAdministrationPage />);
  const region = await screen.findByRole('region', { name: 'User accounts' });
  expect(rowHeaders(region)).toEqual(['user1', 'user2', 'user10']);
  clickSort(region, 'Full name', 'ascending');
  expect(rowHeaders(region)).toEqual(['user10', 'user1', 'user2']);
  clickSort(region, 'Role', 'ascending');
  expect(rowHeaders(region)).toEqual(['user2', 'user1', 'user10']);
  clickSort(region, 'Status', 'ascending');
  expect(rowHeaders(region)).toEqual(['user10', 'user1', 'user2']);
  clickSort(region, 'Status', 'descending');
  expect(rowHeaders(region)).toEqual(['user2', 'user10', 'user1']);
  fireEvent.click(within(region).getByRole('button', { name: 'Change role for user2' }));
  expect(screen.getByRole('heading', { name: 'Change role for user2' })).toBeTruthy();
  expect(calls).toEqual(['GET /api/admin/users']);
});

it('sorts only awaiting batches by quantity, code and dates; missing expiry remains last', async () => {
  const common = {
    productId: 1,
    productSku: 'P1',
    productName: 'Product',
    volumeDm3: 1,
    weightKg: 1,
    warehouseId: 1,
    status: 'AWAITING_PUTAWAY',
  };
  const calls = mockApi({
    'GET /api/products': [{ id: 1, sku: 'P1', name: 'Product' }],
    'GET /api/warehouses/1/batches': [
      {
        ...common,
        id: 1,
        batchCode: 'B-10',
        quantity: 20,
        receivingDate: '2026-12-03',
        expiryDate: null,
      },
      {
        ...common,
        id: 2,
        batchCode: 'B-2',
        quantity: 2,
        receivingDate: '2026-12-01',
        expiryDate: '2027-01-10',
      },
      {
        ...common,
        id: 3,
        batchCode: 'B-1',
        quantity: 10,
        receivingDate: '2026-12-02',
        expiryDate: '2027-01-02',
      },
      {
        ...common,
        id: 4,
        batchCode: 'PLACED',
        quantity: 1,
        receivingDate: '2026-12-01',
        expiryDate: null,
        status: 'PLACED',
      },
    ],
  });
  mount(<ReceiveBatchPage />);
  const region = await screen.findByRole('region', { name: 'Batches awaiting putaway' });
  expect(rowHeaders(region)).toEqual(['B-2', 'B-1', 'B-10']);
  clickSort(region, 'Quantity', 'ascending');
  expect(rowHeaders(region)).toEqual(['B-2', 'B-1', 'B-10']);
  clickSort(region, 'Quantity', 'descending');
  expect(rowHeaders(region)).toEqual(['B-10', 'B-1', 'B-2']);
  clickSort(region, 'Batch code', 'ascending');
  expect(rowHeaders(region)).toEqual(['B-1', 'B-2', 'B-10']);
  clickSort(region, 'Expiry date', 'ascending');
  expect(rowHeaders(region)).toEqual(['B-1', 'B-2', 'B-10']);
  clickSort(region, 'Expiry date', 'descending');
  expect(rowHeaders(region)).toEqual(['B-2', 'B-1', 'B-10']);
  expect(within(region).getByRole('button', { name: 'Continue putaway for B-2' })).toBeTruthy();
  expect(calls.length).toBe(2);
});

it('sorts CSV errors numerically by line or alphabetically by reason', async () => {
  const calls = mockApi({
    'POST /api/imports/products': { id: 1 },
    'GET /api/imports/products/1': {
      id: 1,
      fileName: 'fixture.csv',
      status: 'completed',
      total: 3,
      imported: 0,
      skipped: 0,
      failed: 3,
      failureReason: null,
      errors: [
        { line: 10, reason: 'Missing value' },
        { line: 2, reason: 'Wrong format' },
        { line: 3, reason: 'Duplicate SKU' },
      ],
    },
  });
  mount(<ProductImportPage />);
  const input = screen.getByLabelText('Products CSV');
  fireEvent.change(input, {
    target: { files: [new File(['test'], 'fixture.csv', { type: 'text/csv' })] },
  });
  fireEvent.submit(input.closest('form')!);
  const region = await screen.findByRole('region', { name: 'Import errors' });
  const lines = () =>
    within(region)
      .getAllByRole('row')
      .slice(1)
      .map((row) => within(row).getAllByRole('cell')[0].textContent);
  expect(lines()).toEqual(['2', '3', '10']);
  clickSort(region, 'Line', 'descending');
  expect(lines()).toEqual(['10', '3', '2']);
  clickSort(region, 'Reason', 'ascending');
  expect(lines()).toEqual(['3', '10', '2']);
  clickSort(region, 'Reason', 'descending');
  expect(lines()).toEqual(['2', '10', '3']);
  expect(calls.length).toBe(2);
});

it('sorts zones by utilization but leaves the warehouse total fixed and location filters independent', async () => {
  const common = {
    maxWeightKg: 100,
    distanceToReceivingM: 0,
    distanceToPickingM: 0,
    distanceToShippingM: 0,
    active: true,
  };
  const calls = mockApi({
    'GET /api/warehouses/1/locations': [
      {
        ...common,
        id: 1,
        code: 'A',
        zoneId: 1,
        zoneName: 'Alpha',
        occupiedDm3: 8,
        capacityDm3: 10,
      },
      {
        ...common,
        id: 2,
        code: 'B',
        zoneId: 2,
        zoneName: 'Beta',
        occupiedDm3: 20,
        capacityDm3: 100,
      },
      {
        ...common,
        id: 3,
        code: 'C',
        zoneId: 3,
        zoneName: 'Gamma',
        occupiedDm3: 5,
        capacityDm3: 10,
      },
    ],
  });
  mount(<LocationsPage />);
  const region = await screen.findByRole('region', { name: 'Warehouse utilization' });
  expect(rowHeaders(region)).toEqual(['Warehouse total', 'Alpha', 'Beta', 'Gamma']);
  clickSort(region, 'Utilization', 'ascending');
  expect(rowHeaders(region)).toEqual(['Warehouse total', 'Beta', 'Gamma', 'Alpha']);
  clickSort(region, 'Utilization', 'descending');
  expect(rowHeaders(region)).toEqual(['Warehouse total', 'Alpha', 'Gamma', 'Beta']);
  fireEvent.change(screen.getByLabelText('Storage zone'), { target: { value: '2' } });
  expect(rowHeaders(region)).toEqual(['Warehouse total', 'Alpha', 'Gamma', 'Beta']);
  expect(calls.length).toBe(1);
});

it('sorts both optional forecast columns without rerunning classification or moving missing values first', async () => {
  const common = { abcClass: 'A', xyzClass: 'X', movementCount: 1, cv: 0.1 };
  const calls = mockApi({
    'POST /api/classifications/run': {
      runId: 1,
      windowStart: '2026-12-01',
      windowEnd: '2026-12-06',
      abcAShare: 0.8,
      abcBShare: 0.15,
      forecastDays: 3,
      products: [
        { ...common, productId: 1, sku: 'SKU-1', forecast: { dailyUnits: 10, proximityShare: 0 } },
        { ...common, productId: 2, sku: 'SKU-2', forecast: null },
        { ...common, productId: 3, sku: 'SKU-3', forecast: { dailyUnits: 2, proximityShare: 0 } },
      ],
    },
  });
  mount(<ClassificationPage />);
  fireEvent.change(screen.getByLabelText('Start date'), { target: { value: '2026-12-01' } });
  fireEvent.change(screen.getByLabelText('End date'), { target: { value: '2026-12-06' } });
  fireEvent.change(screen.getByLabelText('Forecast horizon (days, optional)'), {
    target: { value: '3' },
  });
  fireEvent.click(screen.getByRole('button', { name: 'Run classification' }));
  const region = await screen.findByRole('region', { name: 'Product classification results' });
  for (const name of ['Forecast units/day', 'Forecast total (units)']) {
    clickSort(region, name, 'ascending');
    expect(rowHeaders(region)).toEqual(['SKU-3', 'SKU-1', 'SKU-2']);
    clickSort(region, name, 'descending');
    expect(rowHeaders(region)).toEqual(['SKU-1', 'SKU-3', 'SKU-2']);
  }
  expect(calls).toEqual(['POST /api/classifications/run']);
});

it('sorts checkpoint utilization by the selected strategy and preserves missing results', () => {
  const row: Observation = {
    scenario: { type: 'S1', seed: 1, scale: 'MICRO', purpose: 'TUNING', startDate: '2026-12-01' },
    strategy: 'nearest_feasible',
    metrics: {
      kpi1: 1,
      kpi2: 0,
      kpi3: 20,
      kpi4: 0,
      si1: null,
      si2: 100,
      accepted: 1,
      rejected: 0,
      rejectedVolume: 0,
      shortLifeCount: 0,
      runtimeMs: 1,
      checkpointUtilization: { '1': 40, '2': 10, '10': 30 },
    },
  };
  render(
    <ExperimentResultsTable
      rows={[
        row,
        {
          ...row,
          strategy: 'pick_frequency',
          metrics: { ...row.metrics, checkpointUtilization: { '1': 5, '2': 20 } },
        },
      ]}
    />,
  );
  const region = screen.getByRole('region', { name: 'Checkpoint utilization' });
  expect(rowHeaders(region)).toEqual(['1', '2', '10']);
  clickSort(region, 'B1 — Nearest feasible', 'ascending');
  expect(rowHeaders(region)).toEqual(['2', '10', '1']);
  clickSort(region, 'B2 — Pick frequency', 'ascending');
  expect(rowHeaders(region)).toEqual(['1', '2', '10']);
  clickSort(region, 'B2 — Pick frequency', 'descending');
  expect(rowHeaders(region)).toEqual(['2', '1', '10']);
});
