import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import WarehouseStructurePanel from '../components/WarehouseStructurePanel';
import type { LocationInput, ZoneInput } from '../services/warehouseStructureService';

type Zone = ZoneInput & { id: number };
type Location = LocationInput & { id: number; version: number };
type Write = { method: string; path: string; body: Record<string, unknown> };

const base = '/api/warehouses/1/structure';
const limits = {
  capacityDm3: 100,
  maxWeightKg: 50,
  maxLengthMm: 1000,
  maxWidthMm: 1000,
  maxHeightMm: 1000,
  distanceToReceivingM: 10,
  distanceToPickingM: 5,
  distanceToShippingM: 15,
};
const numberFields = [
  'Volume capacity (dm³)',
  'Weight limit (kg)',
  'Max length (mm)',
  'Max width (mm)',
  'Max height (mm)',
  'Distance to receiving (m)',
  'Distance to picking (m)',
  'Distance to shipping (m)',
];

function mockWarehouse() {
  const state = {
    zones: [
      { id: 1, code: 'Z-1', name: 'Storage', tierToPicking: 'FAST', tierToShipping: 'MIDDLE' },
    ] as Zone[],
    locations: [
      { id: 10, zoneId: 1, code: 'EXISTING', active: true, version: 4, ...limits },
    ] as Location[],
    failNextLocation: false,
  };
  const writes: Write[] = [];
  let nextLocation = 11;
  let nextZone = 2;
  vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = String(input);
    const method = init?.method ?? 'GET';
    const response = (body: unknown, status = 200) =>
      new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json' },
      });
    if (method === 'GET' && path === base) {
      return response({ zones: state.zones, locations: state.locations });
    }
    const body = JSON.parse(String(init?.body)) as Record<string, unknown>;
    writes.push({ method, path, body });
    if (path === `${base}/zones` && method === 'POST') {
      const saved = { ...(body as ZoneInput), id: nextZone++ };
      state.zones.push(saved);
      return response(saved, 201);
    }
    if (method === 'PUT' && path.startsWith(`${base}/zones/`)) {
      const id = Number(path.split('/').at(-1));
      const saved = { ...(body as ZoneInput), id };
      state.zones = state.zones.map((zone) => (zone.id === id ? saved : zone));
      return response(saved);
    }
    if (path.startsWith(`${base}/locations`) && state.failNextLocation) {
      state.failNextLocation = false;
      return response({ message: 'Location rejected.' }, 409);
    }
    if (path === `${base}/locations` && method === 'POST') {
      const saved = { ...(body as LocationInput), id: nextLocation++, version: 0 };
      state.locations.push(saved);
      return response(saved, 201);
    }
    if (method === 'PUT' && path.startsWith(`${base}/locations/`)) {
      const id = Number(path.split('/').at(-1));
      const existing = state.locations.find((location) => location.id === id);
      if (!existing || body.version !== existing.version) {
        return response({ message: 'Location version conflict.' }, 409);
      }
      const saved = { ...(body as LocationInput), id, version: existing.version + 1 };
      state.locations = state.locations.map((location) => (location.id === id ? saved : location));
      return response(saved);
    }
    throw new Error(`Unexpected request: ${method} ${path}`);
  });
  return { state, writes };
}

const clients: QueryClient[] = [];
afterEach(() => {
  cleanup();
  clients.splice(0).forEach((client) => client.clear());
  vi.unstubAllGlobals();
});

async function mount() {
  const mock = mockWarehouse();
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  clients.push(client);
  render(
    <QueryClientProvider client={client}>
      <WarehouseStructurePanel warehouseId={1} />
    </QueryClientProvider>,
  );
  await screen.findByRole('heading', { name: 'Manage locations' });
  return { ...mock, client };
}
const field = (label: string) => screen.getByLabelText(label) as HTMLInputElement;
const select = (label: string) => screen.getByLabelText(label) as HTMLSelectElement;
const change = (label: string, value: string) =>
  fireEvent.change(screen.getByLabelText(label), { target: { value } });
const submit = (label: string) =>
  fireEvent.submit(screen.getByRole('button', { name: label }).closest('form')!);

function locationDraft(code: string) {
  change('Location code', code);
  change('Storage zone for location', '1');
  for (const [index, label] of numberFields.entries()) {
    change(label, String(Object.values(limits)[index]));
  }
}

function zoneDraft(code: string) {
  change('Zone code', code);
  change('Zone name', `Zone ${code}`);
}

it('creates consecutive locations with POST, resets the form to New location and retains the zone', async () => {
  const { state, writes } = await mount();
  locationDraft('FIRST');
  submit('Create location');
  await screen.findByText('Location FIRST created. Ready to create another location.');

  expect(select('Storage location').value).toBe('');
  expect(select('Storage zone for location').value).toBe('1');
  expect(field('Location code').value).toBe('');
  for (const label of numberFields) expect(field(label).value).toBe('');
  expect(field('Active').checked).toBe(true);
  expect(within(select('Storage location')).getByRole('option', { name: 'FIRST' })).toBeTruthy();

  locationDraft('SECOND');
  submit('Create location');
  await screen.findByText('Location SECOND created. Ready to create another location.');

  expect(writes.map(({ method, path }) => [method, path])).toEqual([
    ['POST', `${base}/locations`],
    ['POST', `${base}/locations`],
  ]);
  expect(writes.map(({ body }) => body.code)).toEqual(['FIRST', 'SECOND']);
  expect(writes.every(({ body }) => !Object.hasOwn(body, 'version'))).toBe(true);
  expect(state.locations.map((location) => location.code)).toEqual(['EXISTING', 'FIRST', 'SECOND']);
  expect(state.locations[0].version).toBe(4);
});

it('keeps explicit edit mode after saving and uses the returned version for the next update', async () => {
  const { state, writes } = await mount();
  change('Storage location', '10');
  expect(screen.getByText('Editing EXISTING. Saving updates this existing location.')).toBeTruthy();
  change('Location code', 'EDITED');
  submit('Save location changes');
  await screen.findByText('Location EDITED updated.');
  expect(select('Storage location').value).toBe('10');
  expect(field('Location code').value).toBe('EDITED');
  change('Volume capacity (dm³)', '120');
  submit('Save location changes');
  await waitFor(() => expect(writes.length).toBe(2));
  await screen.findByText('Location EDITED updated.');
  expect(writes.map(({ method, path, body }) => [method, path, body.version])).toEqual([
    ['PUT', `${base}/locations/10`, 4],
    ['PUT', `${base}/locations/10`, 5],
  ]);
  expect(state.locations[0].version).toBe(6);
  fireEvent.click(screen.getByRole('button', { name: 'Cancel editing location' }));
  expect(select('Storage location').value).toBe('');
  expect(field('Location code').value).toBe('');
  expect(screen.getByRole('button', { name: 'Create location' })).toBeTruthy();
});

it('preserves a rejected create draft and retries with POST rather than PUT', async () => {
  const { state, writes } = await mount();
  state.failNextLocation = true;
  locationDraft('RETRY');
  submit('Create location');
  await screen.findByText('Location rejected.');
  expect(select('Storage location').value).toBe('');
  expect(field('Location code').value).toBe('RETRY');
  expect(field('Volume capacity (dm³)').value).toBe('100');
  submit('Create location');
  await screen.findByText('Location RETRY created. Ready to create another location.');
  expect(writes.map(({ method, path }) => [method, path])).toEqual([
    ['POST', `${base}/locations`],
    ['POST', `${base}/locations`],
  ]);
  expect(select('Storage location').value).toBe('');
});

it('blocks an edit whose selected location disappears from a refreshed list', async () => {
  const { client, state, writes } = await mount();
  change('Storage location', '10');
  state.locations = [];
  await act(async () => {
    await client.invalidateQueries({ queryKey: ['warehouse-structure', 1] });
  });
  await screen.findByText(
    'Selected location is unavailable or has no version. Choose New location or select it again.',
  );
  expect(select('Storage location').value).toBe('10');
  expect(
    (screen.getByRole('button', { name: 'Save location changes' }) as HTMLButtonElement).disabled,
  ).toBe(true);
  submit('Save location changes');
  expect(writes.length).toBe(0);
  fireEvent.click(screen.getByRole('button', { name: 'Cancel editing location' }));
  expect(select('Storage location').value).toBe('');
});

it('preserves a rejected edit and reloads the current version before retrying', async () => {
  const { state, writes } = await mount();
  change('Storage location', '10');
  change('Location code', 'EDIT-RETRY');
  state.locations[0].version = 5;
  submit('Save location changes');
  await screen.findByText('Location version conflict.');
  expect(select('Storage location').value).toBe('10');
  expect(field('Location code').value).toBe('EDIT-RETRY');
  fireEvent.click(screen.getByRole('button', { name: 'Reload location' }));
  await waitFor(() => expect(field('Location code').value).toBe('EXISTING'));
  change('Location code', 'EDITED');
  submit('Save location changes');
  await screen.findByText('Location EDITED updated.');
  expect(writes.map(({ body }) => body.version)).toEqual([4, 5]);
  expect(writes.every(({ method }) => method === 'PUT')).toBe(true);
});

it('creates consecutive storage zones without modifying previous zones', async () => {
  const { state, writes } = await mount();
  zoneDraft('Z-2');
  submit('Create zone');
  await screen.findByText('Zone Z-2 created. Ready to create another zone.');
  expect(select('Storage zone').value).toBe('');
  expect(field('Zone code').value).toBe('');
  expect(field('Zone name').value).toBe('');
  expect(
    within(select('Storage zone')).getByRole('option', { name: 'Z-2 — Zone Z-2' }),
  ).toBeTruthy();
  zoneDraft('Z-3');
  submit('Create zone');
  await screen.findByText('Zone Z-3 created. Ready to create another zone.');
  expect(writes.map(({ method, path }) => [method, path])).toEqual([
    ['POST', `${base}/zones`],
    ['POST', `${base}/zones`],
  ]);
  expect(state.zones.map((zone) => zone.code)).toEqual(['Z-1', 'Z-2', 'Z-3']);
});

it('keeps zone edit mode after an update and allows cancelling back to New zone', async () => {
  const { writes } = await mount();
  change('Storage zone', '1');
  change('Zone name', 'Updated name');
  submit('Save zone changes');
  await screen.findByText('Zone Z-1 updated.');
  expect(select('Storage zone').value).toBe('1');
  expect(field('Zone name').value).toBe('Updated name');
  expect(writes.map(({ method, path }) => [method, path])).toEqual([['PUT', `${base}/zones/1`]]);
  fireEvent.click(screen.getByRole('button', { name: 'Cancel editing zone' }));
  expect(select('Storage zone').value).toBe('');
  expect(field('Zone code').value).toBe('');
});
