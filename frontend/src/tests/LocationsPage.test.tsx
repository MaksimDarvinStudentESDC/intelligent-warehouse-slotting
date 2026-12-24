import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import LocationsPage from '../pages/LocationsPage';
import { getLocations } from '../services/locationService';
import type { Location } from '../types/api';

vi.mock('../services/locationService', () => ({ getLocations: vi.fn() }));

afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

const defaults = {
  maxWeightKg: 100,
  distanceToReceivingM: 0,
  distanceToPickingM: 0,
  distanceToShippingM: 0,
  active: true,
};

// Intentionally unordered, with unpadded codes, numeric values and zone names
// whose alphabetic ordering differs from their IDs.
const locations: Location[] = [
  {
    ...defaults,
    id: 1,
    code: 'ST-10',
    zoneId: 1,
    zoneName: 'Beta',
    occupiedDm3: 20,
    capacityDm3: 100,
  },
  {
    ...defaults,
    id: 2,
    code: 'ST-2',
    zoneId: 2,
    zoneName: 'Alpha',
    occupiedDm3: 2,
    capacityDm3: 10,
  },
  {
    ...defaults,
    id: 3,
    code: 'ST-1',
    zoneId: 1,
    zoneName: 'Beta',
    occupiedDm3: 50,
    capacityDm3: 50,
  },
  { ...defaults, id: 4, code: 'ST-3', zoneId: 3, occupiedDm3: 29, capacityDm3: 30 },
];

const ascendingCodes = ['ST-1', 'ST-2', 'ST-3', 'ST-10'];

async function mount() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  vi.mocked(getLocations).mockResolvedValue(locations);
  render(
    <QueryClientProvider client={client}>
      <LocationsPage />
    </QueryClientProvider>,
  );
  const region = await screen.findByRole('region', { name: 'Warehouse storage locations' });
  return { client, region };
}

function codes(region: HTMLElement) {
  return within(region)
    .getAllByRole('row')
    .slice(1)
    .map((row) => within(row).getAllByRole('cell')[0].textContent);
}

it.each([
  ['Location', ascendingCodes, ['ST-10', 'ST-3', 'ST-2', 'ST-1']],
  ['Zone', ['ST-2', 'ST-1', 'ST-10', 'ST-3'], ['ST-3', 'ST-1', 'ST-10', 'ST-2']],
  ['Occupied', ['ST-2', 'ST-10', 'ST-3', 'ST-1'], ['ST-1', 'ST-3', 'ST-10', 'ST-2']],
  ['Capacity', ['ST-2', 'ST-3', 'ST-1', 'ST-10'], ['ST-10', 'ST-1', 'ST-3', 'ST-2']],
  ['Free space', ['ST-1', 'ST-3', 'ST-2', 'ST-10'], ['ST-10', 'ST-2', 'ST-3', 'ST-1']],
] as const)('sorts %s ascending and descending without refetching', async (label, asc, desc) => {
  const { region } = await mount();
  const header = within(region).getByRole('columnheader', { name: label });
  const button = within(header).getByRole('button', { name: label });
  expect(codes(region)).toEqual(ascendingCodes);

  if (label !== 'Location') fireEvent.click(button);
  expect(header.getAttribute('aria-sort')).toBe('ascending');
  expect(codes(region)).toEqual(asc);

  fireEvent.click(button);
  expect(header.getAttribute('aria-sort')).toBe('descending');
  expect(codes(region)).toEqual(desc);
  expect(
    within(region)
      .getAllByRole('columnheader')
      .filter((item) => item.hasAttribute('aria-sort')),
  ).toEqual([header]);
  expect(getLocations).toHaveBeenCalledTimes(1);
});

it('preserves filters, totals and sort direction when location data refreshes', async () => {
  const { client, region } = await mount();
  const totals = screen.getByRole('region', { name: 'Warehouse utilization' });
  const originalTotals = totals.textContent;
  const capacity = within(region).getByRole('button', { name: 'Capacity' });
  fireEvent.click(capacity);
  fireEvent.click(capacity);

  fireEvent.change(screen.getByLabelText('Storage zone'), { target: { value: '1' } });
  expect(codes(region)).toEqual(['ST-10', 'ST-1']);
  fireEvent.click(screen.getByLabelText('Only cells with free space'));
  expect(codes(region)).toEqual(['ST-10']);
  expect(totals.textContent).toBe(originalTotals);
  expect(screen.getByRole('status').textContent).toContain('Showing 1 of 4 locations');

  vi.mocked(getLocations).mockResolvedValue(
    locations.map((location) =>
      location.id === 3 ? { ...location, occupiedDm3: 0, capacityDm3: 200 } : location,
    ),
  );
  await act(async () => {
    await client.invalidateQueries({ queryKey: ['locations'] });
  });

  await waitFor(() => expect(codes(region)).toEqual(['ST-1', 'ST-10']));
  expect(
    within(region).getByRole('columnheader', { name: 'Capacity' }).getAttribute('aria-sort'),
  ).toBe('descending');
  expect(screen.getByRole('status').textContent).toContain('Showing 2 of 4 locations');
  expect(totals.textContent).not.toBe(originalTotals);

  fireEvent.click(within(region).getByRole('button', { name: 'Free space' }));
  expect(codes(region)).toEqual(['ST-10', 'ST-1']);
  expect(
    within(region).getByRole('columnheader', { name: 'Free space' }).getAttribute('aria-sort'),
  ).toBe('ascending');
  expect(
    within(region).getByRole('columnheader', { name: 'Capacity' }).hasAttribute('aria-sort'),
  ).toBe(false);
});
