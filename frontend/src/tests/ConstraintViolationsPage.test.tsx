import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import ConstraintViolationsPage from '../pages/ConstraintViolationsPage';
import { canAccess } from '../context/permissions';
import { api } from '../services/apiClient';

vi.mock('../services/apiClient', () => ({ api: vi.fn() }));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

it('shows recorded reasons and confirms when the selected category has no entries', async () => {
  vi.mocked(api)
    .mockResolvedValueOnce({
      content: [
        {
          id: 1,
          batchId: 23,
          batchCode: 'TEST-23',
          locationId: 4,
          locationCode: 'ST-01',
          category: 'CAPACITY',
          reason: 'INSUFFICIENT_VOLUME',
          occurredAt: '2026-12-07T10:00:00Z',
        },
      ],
      hasNext: false,
    })
    .mockResolvedValueOnce({ content: [], hasNext: false });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ConstraintViolationsPage />
    </QueryClientProvider>,
  );
  expect(await screen.findByText('INSUFFICIENT_VOLUME')).toBeTruthy();
  expect(screen.getByText('TEST-23 (#23)')).toBeTruthy();
  fireEvent.change(screen.getByLabelText('Category'), { target: { value: 'COMPATIBILITY' } });
  fireEvent.click(screen.getByRole('button', { name: 'Apply filters' }));
  expect(await screen.findByText('No constraint violations found for these filters.')).toBeTruthy();
  expect(api).toHaveBeenLastCalledWith('/warehouses/1/violations?page=0&category=COMPATIBILITY');
});

it('grants the report route to managers', () => {
  expect(canAccess('manager', '/violations')).toBe(true);
  for (const role of ['planner', 'operator', 'business_manager', 'admin'] as const) {
    expect(canAccess(role, '/violations')).toBe(false);
  }
});
