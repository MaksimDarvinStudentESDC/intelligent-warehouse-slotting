import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import ClassificationPage from '../pages/ClassificationPage';
import { api } from '../services/apiClient';

vi.mock('../services/apiClient', () => ({ api: vi.fn() }));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

it('sorts numeric results and combines ABC and XYZ filters without rerunning classification', async () => {
  vi.mocked(api).mockResolvedValue({
    runId: 1,
    windowStart: '2026-12-01',
    windowEnd: '2026-12-06',
    abcAShare: 0.8,
    abcBShare: 0.15,
    products: [
      { productId: 1, sku: 'SKU-1', abcClass: 'A', xyzClass: 'X', movementCount: 20, cv: 0.1 },
      {
        productId: 2,
        sku: 'SKU-2',
        abcClass: 'A',
        xyzClass: null,
        xyzNote: 'insufficient data',
        movementCount: 2,
        cv: null,
      },
      { productId: 3, sku: 'SKU-3', abcClass: 'B', xyzClass: 'X', movementCount: 10, cv: 0.2 },
    ],
  });
  const client = new QueryClient();
  render(
    <QueryClientProvider client={client}>
      <ClassificationPage />
    </QueryClientProvider>,
  );
  fireEvent.change(screen.getByLabelText('Start date'), { target: { value: '2026-12-01' } });
  fireEvent.change(screen.getByLabelText('End date'), { target: { value: '2026-12-06' } });
  fireEvent.click(screen.getByRole('button', { name: 'Run classification' }));
  await screen.findByText('SKU-1');

  const skus = () => screen.getAllByRole('rowheader').map((cell) => cell.textContent);
  const picks = screen.getByRole('button', { name: 'Picks' });
  fireEvent.click(picks);
  expect(skus()).toEqual(['SKU-2', 'SKU-3', 'SKU-1']);
  fireEvent.click(picks);
  expect(skus()).toEqual(['SKU-1', 'SKU-3', 'SKU-2']);

  fireEvent.change(screen.getByLabelText('ABC class'), { target: { value: 'A' } });
  fireEvent.change(screen.getByLabelText('XYZ class'), { target: { value: 'insufficient' } });
  expect(skus()).toEqual(['SKU-2']);
  fireEvent.change(screen.getByLabelText('ABC class'), { target: { value: 'B' } });
  expect(screen.getByRole('status').textContent).toBe('No products match these filters.');
  expect(vi.mocked(api)).toHaveBeenCalledTimes(1);
});

it('requests the selected horizon and renders forecast totals and sparse history', async () => {
  vi.mocked(api).mockResolvedValue({
    runId: 2,
    windowStart: '2026-12-01',
    windowEnd: '2026-12-07',
    abcAShare: 0.8,
    abcBShare: 0.15,
    forecastDays: 3,
    products: [
      {
        productId: 1,
        sku: 'SKU-1',
        abcClass: 'A',
        xyzClass: 'X',
        movementCount: 20,
        cv: 0.1,
        forecast: { dailyUnits: 10, proximityShare: 0 },
      },
      { productId: 2, sku: 'SKU-2', abcClass: 'C', xyzClass: null, forecast: null },
    ],
  });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ClassificationPage />
    </QueryClientProvider>,
  );
  fireEvent.change(screen.getByLabelText('Start date'), { target: { value: '2026-12-01' } });
  fireEvent.change(screen.getByLabelText('End date'), { target: { value: '2026-12-07' } });
  fireEvent.change(screen.getByLabelText('Forecast horizon (days, optional)'), {
    target: { value: '3' },
  });
  fireEvent.click(screen.getByRole('button', { name: 'Run classification' }));

  expect(await screen.findByText('Insufficient history')).toBeTruthy();
  expect(screen.getByRole('cell', { name: '30' })).toBeTruthy();
  expect(api).toHaveBeenCalledWith(
    '/classifications/run',
    expect.objectContaining({ body: expect.stringContaining('"forecastDays":3') }),
  );
});
