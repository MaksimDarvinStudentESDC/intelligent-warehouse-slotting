import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import MovementHistoryTable from '../components/MovementHistoryTable';
import RecommendationCard from '../components/RecommendationCard';
import WarehouseStructurePanel from '../components/WarehouseStructurePanel';
import { AuthProvider } from '../context/AuthContext';
import CompareStrategiesPage from '../pages/CompareStrategiesPage';
import ProductCatalogPage from '../pages/ProductCatalogPage';
import ProductImportPage from '../pages/ProductImportPage';
import ReceiveBatchPage from '../pages/ReceiveBatchPage';
import UserAdministrationPage from '../pages/UserAdministrationPage';
import type { StockMovementResponse } from '../types/api';

// Harmless local markers: test for preservation of literal text and absence of
// parsed HTML, including event-handler attributes. No network request is made.
const markup = (label: string) => `<b data-nfr3-xss>${label}</b>`;
const imageMarkup = '<img data-nfr3-xss src="nfr3-test" onerror="void(0)">';
const scriptMarkup = '<script data-nfr3-xss>void(0)</script>';
const clients: QueryClient[] = [];

function mount(component: ReactNode) {
  sessionStorage.clear();
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  });
  clients.push(client);
  return render(
    <QueryClientProvider client={client}>
      <AuthProvider>{component}</AuthProvider>
    </QueryClientProvider>,
  );
}

// Stub the HTTP transport, not the page or API client. All API requests must
// match a declared fixture; this cannot contact the deployed application.
function mockApi(routes: Record<string, unknown>, errors: Record<string, number> = {}) {
  vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${String(input)}`;
    if (!Object.prototype.hasOwnProperty.call(routes, key))
      throw new Error(`Unexpected API request: ${key}`);
    return new Response(JSON.stringify(routes[key]), {
      status: errors[key] ?? 200,
      headers: { 'Content-Type': 'application/json' },
    });
  });
}

function expectInert(container: HTMLElement) {
  expect(container.querySelector('[data-nfr3-xss]')).toBeNull();
  expect(container.querySelector('script, img[src="nfr3-test"], [onerror], [onload]')).toBeNull();
}

afterEach(() => {
  cleanup();
  clients.splice(0).forEach((client) => client.clear());
  sessionStorage.clear();
  vi.unstubAllGlobals();
});

describe('NFR3 — render untrusted API data as text', () => {
  it('preserves product SKU and name in the catalog and edit form', async () => {
    const sku = markup('SKU');
    mockApi({
      'GET /api/warehouses/1/compatibility-groups': [],
      'GET /api/products/catalog': [
        {
          id: 1,
          warehouseId: 1,
          sku,
          name: imageMarkup,
          lengthMm: 100,
          widthMm: 100,
          heightMm: 100,
          unitVolumeDm3: 1,
          unitWeightKg: 1,
          compatibilityGroupId: null,
          shelfLifeDays: null,
          outboundFlow: 'PICKING',
          archived: false,
        },
      ],
    });
    const { container } = mount(<ProductCatalogPage />);
    expect(await screen.findByRole('rowheader', { name: sku })).toBeTruthy();
    expect(screen.getByText(imageMarkup).textContent).toBe(imageMarkup);
    expectInert(container);
    fireEvent.click(screen.getByRole('button', { name: `Edit ${sku}` }));
    expect((screen.getByLabelText('SKU') as HTMLInputElement).value).toBe(sku);
    expect((screen.getByLabelText('Product name') as HTMLInputElement).value).toBe(imageMarkup);
    expectInert(container);
  });

  it('preserves a batch code in awaiting putaway and the saved batch details', async () => {
    const code = markup('batch');
    mockApi({
      'GET /api/products': [{ id: 1, sku: 'SAFE-SKU', name: imageMarkup }],
      'GET /api/warehouses/1/batches': [
        {
          id: 42,
          productId: 1,
          batchCode: code,
          quantity: 5,
          volumeDm3: 10,
          weightKg: 20,
          receivingDate: '2026-12-01',
          expiryDate: null,
          productName: imageMarkup,
          productSku: 'SAFE-SKU',
          status: 'AWAITING_PUTAWAY',
        },
      ],
      'GET /api/recommendations/batches/42?strategy=weighted_score': {
        batchId: 42,
        strategy: 'weighted_score',
        feasibleCount: 0,
        recommendations: [],
      },
    });
    const { container } = mount(<ReceiveBatchPage />);
    expect(await screen.findByRole('rowheader', { name: code })).toBeTruthy();
    expectInert(container);
    fireEvent.click(screen.getByRole('button', { name: `Continue putaway for ${code}` }));
    expect(await screen.findByText(`SAFE-SKU — ${imageMarkup}`, { selector: 'dd' })).toBeTruthy();
    expect(screen.getAllByText(code)).toHaveLength(2);
    expect(await screen.findByText('No suitable storage locations')).toBeTruthy();
    expectInert(container);
  });

  it('preserves zone and location labels in dropdowns and their edit inputs', async () => {
    const zoneCode = markup('zone');
    const locationCode = markup('cell');
    mockApi({
      'GET /api/warehouses/1/structure': {
        zones: [
          {
            id: 1,
            code: zoneCode,
            name: imageMarkup,
            tierToPicking: 'FAST',
            tierToShipping: 'MIDDLE',
          },
        ],
        locations: [
          {
            id: 2,
            zoneId: 1,
            code: locationCode,
            capacityDm3: 100,
            maxWeightKg: 100,
            maxLengthMm: 1000,
            maxWidthMm: 1000,
            maxHeightMm: 1000,
            distanceToReceivingM: 1,
            distanceToPickingM: 2,
            distanceToShippingM: 3,
            active: true,
            version: 0,
          },
        ],
      },
    });
    const { container } = mount(<WarehouseStructurePanel warehouseId={1} />);
    const zones = await screen.findByLabelText('Storage zone');
    expect(
      within(zones).getByRole('option', { name: `${zoneCode} — ${imageMarkup}` }),
    ).toBeTruthy();
    const locations = screen.getByLabelText('Storage location');
    expect(within(locations).getByRole('option', { name: locationCode })).toBeTruthy();
    expectInert(container);
    fireEvent.change(zones, { target: { value: '1' } });
    fireEvent.change(locations, { target: { value: '2' } });
    expect((screen.getByLabelText('Zone code') as HTMLInputElement).value).toBe(zoneCode);
    expect((screen.getByLabelText('Zone name') as HTMLInputElement).value).toBe(imageMarkup);
    expect((screen.getByLabelText('Location code') as HTMLInputElement).value).toBe(locationCode);
    expectInert(container);
  });

  it('preserves batch, product, location and override reason in movement history', () => {
    const movement: StockMovementResponse = {
      id: 1,
      warehouseId: 1,
      batchId: 2,
      batchCode: markup('batch'),
      productId: 3,
      productName: markup('product'),
      fromLocationId: 4,
      fromLocationCode: markup('from'),
      toLocationId: 5,
      toLocationCode: markup('to'),
      movementType: 'putaway',
      performedBy: 6,
      performedAt: '2026-12-22T12:00:00Z',
      isOverride: true,
      overrideReason: imageMarkup,
    };
    const { container } = mount(<MovementHistoryTable movements={[movement]} />);
    for (const value of [
      movement.batchCode,
      movement.productName,
      movement.fromLocationCode,
      movement.toLocationCode,
      movement.overrideReason,
    ]) {
      expect(screen.getByText(value!).textContent).toBe(value);
    }
    expectInert(container);
  });

  it('preserves account login, display name and action heading in user administration', async () => {
    const login = markup('account');
    mockApi({
      'GET /api/admin/users': [
        { id: 7, login, fullName: scriptMarkup, role: 'planner', active: true },
      ],
    });
    const { container } = mount(<UserAdministrationPage />);
    expect(await screen.findByRole('rowheader', { name: login })).toBeTruthy();
    expect(screen.getByText(scriptMarkup).textContent).toBe(scriptMarkup);
    expectInert(container);
    fireEvent.click(screen.getByRole('button', { name: `Change role for ${login}` }));
    expect(screen.getByRole('heading', { name: `Change role for ${login}` })).toBeTruthy();
    expectInert(container);
  });

  it('preserves experiment labels, saved protocol and scenario error text', async () => {
    const name = markup('experiment');
    const protocol = JSON.stringify({ implementationVersion: scriptMarkup });
    const scenario = markup('scenario');
    const summary = { id: 1, name, locked_at: null, outcome_level: null };
    mockApi({
      'GET /api/experiments': [summary],
      'GET /api/experiments/1': {
        experiment: { ...summary, protocol },
        runs: [
          {
            id: 1,
            name: scenario,
            seed: 1,
            kind: 'ordinary',
            status: 'failed',
            is_valid: false,
            error_message: imageMarkup,
          },
        ],
      },
      'GET /api/experiments/1/results': [],
      'GET /api/experiments/1/comparison': {
        valid: false,
        outcome: 'NOT_EVALUATED',
        notes: [],
        statistics: { S1: {}, S2: {}, S3: {} },
      },
    });
    const { container } = mount(<CompareStrategiesPage />);
    expect(await screen.findByRole('heading', { name: `#1 — ${name}` })).toBeTruthy();
    expect(screen.getByRole('option', { name: `#1 — ${name}` })).toBeTruthy();
    fireEvent.click(screen.getByText('Saved protocol'));
    expect(screen.getByText(protocol).textContent).toBe(protocol);
    fireEvent.click(screen.getByText('Scenario statuses'));
    expect(screen.getByText(`${scenario}: failed (invalid) — ${imageMarkup}`).textContent).toBe(
      `${scenario}: failed (invalid) — ${imageMarkup}`,
    );
    expectInert(container);
  });

  it('preserves imported file name, failure reason and CSV row error in job details', async () => {
    const fileName = `${markup('file')}.csv`;
    mockApi({
      'POST /api/imports/products': { id: 1 },
      'GET /api/imports/products/1': {
        id: 1,
        fileName,
        status: 'failed',
        total: 1,
        imported: 0,
        skipped: 0,
        failed: 1,
        errors: [{ line: 2, reason: scriptMarkup }],
        failureReason: imageMarkup,
      },
    });
    const { container } = mount(<ProductImportPage />);
    const file = new File(['sku,name\nDEMO,Test\n'], 'fixture.csv', { type: 'text/csv' });
    fireEvent.change(screen.getByLabelText('Products CSV'), { target: { files: [file] } });
    // Submit directly because jsdom does not update native file-input validity.
    expect(
      (screen.getByRole('button', { name: 'Import products' }) as HTMLButtonElement).disabled,
    ).toBe(false);
    fireEvent.submit(screen.getByLabelText('Products CSV').closest('form')!);
    expect(await screen.findByText(`${fileName} · failed · 1 / 1`)).toBeTruthy();
    expect(screen.getByText(imageMarkup).textContent).toBe(imageMarkup);
    expect(screen.getByText(scriptMarkup).textContent).toBe(scriptMarkup);
    expectInert(container);
  });

  it('preserves a rejected upload error returned by the real API client', async () => {
    const route = 'POST /api/imports/products';
    mockApi({ [route]: { message: imageMarkup } }, { [route]: 400 });
    const { container } = mount(<ProductImportPage />);
    fireEvent.change(screen.getByLabelText('Products CSV'), {
      target: { files: [new File(['test'], 'fixture.csv', { type: 'text/csv' })] },
    });
    // Submit directly because jsdom does not update native file-input validity.
    expect(
      (screen.getByRole('button', { name: 'Import products' }) as HTMLButtonElement).disabled,
    ).toBe(false);
    fireEvent.submit(screen.getByLabelText('Products CSV').closest('form')!);
    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText(imageMarkup).textContent).toBe(imageMarkup);
    expectInert(container);
  });

  it('preserves recommendation location code and algorithm explanation', () => {
    const code = markup('cell');
    const { container } = mount(
      <RecommendationCard
        item={{
          rank: 1,
          locationId: 2,
          locationCode: code,
          distanceMeters: 7,
          explanation: imageMarkup,
          scoreBreakdown: null,
          locationVersion: 0,
        }}
        strategy="nearest_feasible"
        selected={false}
        disabled={false}
        onSelect={() => {}}
      />,
    );
    expect(screen.getByText(`#1 · ${code}`).textContent).toBe(`#1 · ${code}`);
    fireEvent.click(screen.getByText('Algorithm explanation'));
    expect(screen.getByText(imageMarkup).textContent).toBe(imageMarkup);
    expectInert(container);
  });
});
