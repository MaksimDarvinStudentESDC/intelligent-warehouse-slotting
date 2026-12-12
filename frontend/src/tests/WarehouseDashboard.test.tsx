import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import LocationsPage from '../pages/LocationsPage';
import LatestExperimentSummary from '../components/LatestExperimentSummary';
import { getLocations } from '../services/locationService';
import { getComparison, listExperiments } from '../services/experimentService';

vi.mock('../services/locationService', () => ({ getLocations: vi.fn() }));
vi.mock('../services/experimentService', () => ({
  listExperiments: vi.fn(),
  getComparison: vi.fn(),
}));

afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

function mount(component: React.ReactNode) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}>{component}</QueryClientProvider>);
  return client;
}

it('keeps weighted utilization totals independent of filters and refreshes them after invalidation', async () => {
  const defaults = {
    maxWeightKg: 100,
    distanceToReceivingM: 0,
    distanceToPickingM: 0,
    distanceToShippingM: 0,
    active: true,
  };
  const locations = [
    { ...defaults, id: 1, code: 'A01', zoneId: 1, occupiedDm3: 10, capacityDm3: 10 },
    { ...defaults, id: 2, code: 'A02', zoneId: 1, occupiedDm3: 0, capacityDm3: 30 },
    { ...defaults, id: 3, code: 'B01', zoneId: 2, occupiedDm3: 10, capacityDm3: 60 },
  ];
  vi.mocked(getLocations).mockResolvedValue(locations);
  const client = mount(<LocationsPage />);
  const totals = await screen.findByRole('region', { name: 'Warehouse utilization' });
  expect(within(totals).getByText('20%')).toBeTruthy();
  expect(within(totals).getByText('25%')).toBeTruthy();

  fireEvent.change(screen.getByLabelText('Storage zone'), { target: { value: '1' } });
  fireEvent.click(screen.getByLabelText('Only cells with free space'));
  expect(screen.queryByText('A01')).toBeNull();
  expect(screen.queryByText('B01')).toBeNull();
  expect(screen.getByText('A02')).toBeTruthy();
  expect(within(totals).getByText('20%')).toBeTruthy();

  vi.mocked(getLocations).mockResolvedValue(
    locations.map((location) => (location.id === 2 ? { ...location, occupiedDm3: 10 } : location)),
  );
  await act(async () => {
    await client.invalidateQueries({ queryKey: ['locations'] });
  });
  expect(await within(totals).findByText('30%')).toBeTruthy();
});

it('uses the newest completed validation and displays its comparison KPIs', async () => {
  vi.mocked(listExperiments).mockResolvedValue([
    { id: 9, name: 'Running', locked_at: '2026-12-07', outcome_level: null },
    { id: 8, name: 'Completed', locked_at: '2026-12-06', outcome_level: 'partially_achieved' },
    { id: 7, name: 'Older result', locked_at: '2026-12-05', outcome_level: 'achieved' },
  ]);
  const metric = (mean: number) => ({ mean, sampleSd: 0, count: 10 });
  const result = {
    nearest_feasible: { KPI1: metric(20), KPI2: metric(2), KPI3: metric(50), KPI4: metric(0) },
    pick_frequency: { KPI1: metric(15), KPI2: metric(1), KPI3: metric(56), KPI4: metric(0) },
    weighted_score: { KPI1: metric(12), KPI2: metric(0), KPI3: metric(60), KPI4: metric(0) },
  };
  vi.mocked(getComparison).mockResolvedValue({
    valid: true,
    outcome: 'PARTIALLY_ACHIEVED',
    notes: [],
    statistics: { S1: result, S2: result, S3: result },
  });

  mount(<LatestExperimentSummary />);
  expect(await screen.findByText('Outcome: partially achieved')).toBeTruthy();
  expect(screen.getByText('#8 — Completed')).toBeTruthy();
  expect(screen.getAllByRole('rowheader')).toHaveLength(12);
  expect(screen.getAllByText('60')).toHaveLength(3);
  expect(getComparison).toHaveBeenCalledExactlyOnceWith(8, expect.any(AbortSignal));
});
