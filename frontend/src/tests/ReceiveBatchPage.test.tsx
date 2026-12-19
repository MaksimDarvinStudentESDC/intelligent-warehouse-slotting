import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import ReceiveBatchPage from '../pages/ReceiveBatchPage';
import {
  createBatch,
  getActiveProducts,
  getWarehouseBatches,
  recommend,
  updateBatch,
} from '../services/batchService';

import { ApiError } from '../services/apiClient';
import { confirmPlacement } from '../services/placementService';

vi.mock('../services/placementService', () => ({ confirmPlacement: vi.fn() }));
vi.mock('../services/batchService', () => ({
  createBatch: vi.fn(),
  updateBatch: vi.fn(),
  recommend: vi.fn(),
  getActiveProducts: vi.fn(),
  getWarehouseBatches: vi.fn(),
}));
const createBatchMock = vi.mocked(createBatch);
const recommendMock = vi.mocked(recommend);

function renderPage(
  queryClient = new QueryClient({
    defaultOptions: { mutations: { retry: false }, queries: { retry: false } },
  }),
) {
  queryClient.setQueryData(['active-products'], [{ id: 1, sku: 'SKU-1', name: 'Test product' }]);
  return render(
    <QueryClientProvider client={queryClient}>
      <ReceiveBatchPage />
    </QueryClientProvider>,
  );
}
function fillValidFields() {
  fireEvent.change(screen.getByRole('combobox', { name: /Product/i }), {
    target: { value: '1' },
  });
  fireEvent.change(screen.getByRole('textbox', { name: /Batch code/i }), {
    target: { value: 'BATCH-TEST-001' },
  });
  fireEvent.change(screen.getByRole('spinbutton', { name: /Quantity/i }), {
    target: { value: '5' },
  });
}
function submit() {
  fireEvent.click(screen.getByRole('button', { name: /Get recommendation/i }));
}

afterEach(cleanup);
beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(getWarehouseBatches).mockResolvedValue([]);
  vi.mocked(getActiveProducts).mockResolvedValue([{ id: 1, sku: 'SKU-1', name: 'Test product' }]);
});
const duplicateReason = 'Batch code already exists in warehouse';
const generatedCode = /^B-\d{8}-[A-HJ-NP-Z2-9]{6}$/;
function codeField() {
  return screen.getByRole('textbox', { name: /Batch code/i }) as HTMLInputElement;
}

describe('ReceiveBatchPage', () => {
  it('retries only the generated code and ranks the accepted batch once', async () => {
    createBatchMock
      .mockRejectedValueOnce(new ApiError(409, JSON.stringify({ message: duplicateReason })))
      .mockImplementationOnce(async (request) => ({
        ...request,
        id: 45,
        volumeDm3: 1,
        weightKg: 1,
        status: 'AWAITING_PUTAWAY',
      }));
    recommendMock.mockResolvedValueOnce({
      batchId: 45,
      strategy: 'weighted_score',
      feasibleCount: 0,
      recommendations: [],
    });
    renderPage();
    const original = codeField().value;
    fireEvent.change(screen.getByLabelText('Product *'), { target: { value: '1' } });
    submit();
    await screen.findByText('No suitable storage locations');
    expect(createBatchMock).toHaveBeenCalledTimes(2);
    const [first, second] = createBatchMock.mock.calls.map(([request]) => request);
    expect(first.batchCode).toBe(original);
    expect(second.batchCode).not.toBe(original);
    expect(second.batchCode).toMatch(generatedCode);
    expect(second).toEqual({ ...first, batchCode: second.batchCode });
    expect(screen.getByText(second.batchCode)).toBeTruthy();
    expect(recommendMock).toHaveBeenCalledTimes(1);
    expect(recommendMock.mock.calls[0][0].batchId).toBe(45);
  });

  it('stops after three replacements and keeps the last code visible', async () => {
    for (let i = 0; i < 4; i++)
      createBatchMock.mockRejectedValueOnce(new ApiError(409, duplicateReason));
    renderPage();
    fireEvent.change(screen.getByLabelText('Product *'), { target: { value: '1' } });
    submit();
    await screen.findByText('Batch code already exists');
    expect(createBatchMock).toHaveBeenCalledTimes(4);
    expect(codeField().value).toBe(createBatchMock.mock.calls[3][0].batchCode);
    expect(recommendMock).not.toHaveBeenCalled();
  });

  it('does not replace a manually typed code even when it matches the generator format', async () => {
    createBatchMock.mockRejectedValueOnce(new ApiError(409, duplicateReason));
    renderPage();
    fillValidFields();
    fireEvent.change(codeField(), { target: { value: 'B-20261219-A7K92F' } });
    submit();
    await screen.findByText('Batch code already exists');
    expect(createBatchMock).toHaveBeenCalledTimes(1);
    expect(codeField().value).toBe('B-20261219-A7K92F');
  });

  it.each([
    new ApiError(409, 'OTHER_CONFLICT'),
    new ApiError(500, duplicateReason),
    new ApiError(0, 'offline'),
  ])('does not retry unrelated errors (%s)', async (failure) => {
    createBatchMock.mockRejectedValueOnce(failure);
    renderPage();
    const code = codeField().value;
    fireEvent.change(screen.getByLabelText('Product *'), { target: { value: '1' } });
    submit();
    await screen.findByRole('alert');
    expect(createBatchMock).toHaveBeenCalledTimes(1);
    expect(codeField().value).toBe(code);
    expect(recommendMock).not.toHaveBeenCalled();
  });

  it('prefills a stable code and submits it without manual entry', async () => {
    createBatchMock.mockRejectedValueOnce(new Error('Network unavailable'));
    renderPage();
    const code = codeField().value;
    expect(code).toMatch(generatedCode);
    fireEvent.change(screen.getByRole('combobox', { name: /Product/i }), {
      target: { value: '1' },
    });
    fireEvent.change(screen.getByRole('spinbutton', { name: /Quantity/i }), {
      target: { value: '3' },
    });
    expect(codeField().value).toBe(code);
    submit();
    await waitFor(() => expect(createBatchMock).toHaveBeenCalledTimes(1));
    expect(createBatchMock.mock.calls[0]?.[0].batchCode).toBe(code);
    await waitFor(() => expect(codeField().disabled).toBe(false));
    expect(codeField().value).toBe(code);
  });

  it('keeps the supplier code after validation errors', async () => {
    renderPage();
    fireEvent.change(codeField(), { target: { value: 'SUP-42' } });
    submit();
    await screen.findByText('Select a product.');
    expect(codeField().value).toBe('SUP-42');
    expect(createBatchMock).not.toHaveBeenCalled();
  });

  it('shows the saved product and batch when continuing putaway', async () => {
    vi.mocked(getWarehouseBatches).mockResolvedValue([
      {
        id: 42,
        batchCode: 'PENDING-42',
        quantity: 5,
        volumeDm3: 10,
        weightKg: 20,
        receivingDate: '2026-12-01',
        expiryDate: null,
        productName: 'Archived product',
        productSku: 'OLD-SKU',
        status: 'AWAITING_PUTAWAY',
      },
    ]);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score',
      feasibleCount: 0,
      recommendations: [],
    });

    renderPage();
    fireEvent.click(await screen.findByRole('button', { name: 'Continue putaway for PENDING-42' }));
    expect(await screen.findByText('OLD-SKU — Archived product')).toBeTruthy();
    expect(screen.getAllByText('PENDING-42')).toHaveLength(2);
    expect(screen.queryByRole('combobox', { name: 'Product *' })).toBeNull();
    expect(createBatchMock).not.toHaveBeenCalled();

    fireEvent.click(await screen.findByRole('button', { name: 'Back to receiving' }));
    expect(screen.getByRole('combobox', { name: 'Product *' })).toBeTruthy();
  });
  it('updates the awaiting batch and requests a fresh ranking without registering a new batch', async () => {
    const batch = {
      id: 42,
      productId: 1,
      batchCode: 'PENDING-42',
      quantity: 5,
      volumeDm3: 10,
      weightKg: 20,
      receivingDate: '2026-12-01',
      expiryDate: null,
      status: 'AWAITING_PUTAWAY',
    };
    vi.mocked(getWarehouseBatches).mockResolvedValue([batch]);
    vi.mocked(updateBatch).mockResolvedValue({ ...batch, quantity: 7 });
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score',
      feasibleCount: 0,
      recommendations: [],
    });

    renderPage();
    fireEvent.click(await screen.findByRole('button', { name: 'Continue putaway for PENDING-42' }));
    await screen.findByText('No suitable storage locations');
    fireEvent.click(screen.getByRole('button', { name: 'Edit batch' }));
    expect(codeField().value).toBe('PENDING-42');
    const quantity = screen.getByRole('spinbutton', { name: 'Quantity *' }) as HTMLInputElement;
    expect(quantity.value).toBe('5');
    fireEvent.change(quantity, { target: { value: '7' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() => expect(recommendMock).toHaveBeenCalledTimes(2));
    expect(vi.mocked(updateBatch).mock.calls[0]?.[0]).toEqual({
      batchId: 42,
      data: {
        productId: 1,
        batchCode: 'PENDING-42',
        quantity: 7,
        receivingDate: '2026-12-01',
        expiryDate: null,
      },
    });
    expect(createBatchMock).not.toHaveBeenCalled();
    expect(await screen.findByText('7')).toBeTruthy();
  });

  it('edits a newly registered batch and clears the old selection after re-ranking', async () => {
    const batch = {
      id: 42,
      productId: 1,
      productSku: 'SKU-1',
      productName: 'Test product',
      batchCode: 'BATCH-TEST-001',
      quantity: 5,
      volumeDm3: 10,
      weightKg: 20,
      receivingDate: '2026-12-01',
      expiryDate: null,
      status: 'AWAITING_PUTAWAY',
    };
    createBatchMock.mockResolvedValue(batch);
    vi.mocked(updateBatch).mockResolvedValue({ ...batch, quantity: 7 });
    const first = {
      rank: 1,
      locationId: 7,
      locationVersion: 0,
      locationCode: 'ST-07',
      distanceMeters: 12,
      explanation: 'Enough capacity',
      scoreBreakdown: null,
    };
    recommendMock
      .mockResolvedValueOnce({
        batchId: 42,
        strategy: 'weighted_score',
        feasibleCount: 1,
        recommendations: [first],
      })
      .mockResolvedValueOnce({
        batchId: 42,
        strategy: 'weighted_score',
        feasibleCount: 1,
        recommendations: [{ ...first, locationId: 8, locationCode: 'ST-08' }],
      });

    renderPage();
    fillValidFields();
    submit();
    await screen.findByRole('radio', { name: /ST-07/ });
    fireEvent.click(screen.getByRole('button', { name: 'Edit batch' }));
    expect(screen.queryByRole('button', { name: 'Confirm placement' })).toBeNull();
    const quantity = screen.getByRole('spinbutton', { name: 'Quantity *' }) as HTMLInputElement;
    expect(quantity.value).toBe('5');
    fireEvent.change(quantity, { target: { value: '7' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    const refreshed = await screen.findByRole<HTMLInputElement>('radio', { name: /ST-08/ });
    expect(refreshed.checked).toBe(false);
    expect(screen.queryByRole('radio', { name: /ST-07/ })).toBeNull();
    expect(
      screen.getByRole<HTMLButtonElement>('button', { name: 'Confirm placement' }).disabled,
    ).toBe(true);
    expect(vi.mocked(updateBatch).mock.calls[0]?.[0]).toMatchObject({
      batchId: 42,
      data: { quantity: 7 },
    });
    expect(recommendMock.mock.calls.map(([request]) => request.batchId)).toEqual([42, 42]);
    expect(createBatchMock).toHaveBeenCalledTimes(1);
  });

  it('rejects an empty form without calling the backend', async () => {
    renderPage();
    fireEvent.change(codeField(), { target: { value: '' } });
    fireEvent.change(screen.getByRole('spinbutton', { name: /Quantity/i }), {
      target: { value: '0' },
    });
    submit();
    expect(await screen.findByText('Select a product.')).toBeTruthy();
    expect(screen.getByText('Batch code is required.')).toBeTruthy();
    expect(createBatchMock).not.toHaveBeenCalled();
  });
  it('rejects quantity above 9999', async () => {
    renderPage();
    fillValidFields();
    fireEvent.change(screen.getByRole('spinbutton', { name: /Quantity/i }), {
      target: { value: '10000' },
    });
    submit();
    expect(await screen.findByText(/Quantity must be a whole number/i)).toBeTruthy();
    expect(createBatchMock).not.toHaveBeenCalled();
  });
  it('creates a batch and shows ranked recommendations', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 1,
      recommendations: [
        {
          rank: 1,
          locationVersion: 0,
          locationId: 7,
          locationCode: 'ST-07',
          distanceMeters: 12,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
      ],
    });
    renderPage();
    fillValidFields();
    submit();
    expect(await screen.findByText(/Batch #42 registered/i)).toBeTruthy();
    expect(createBatchMock).toHaveBeenCalledTimes(1);
    expect(createBatchMock).toHaveBeenCalledWith(
      expect.objectContaining({ productId: 1, batchCode: 'BATCH-TEST-001', quantity: 5 }),
    );
    expect(recommendMock).toHaveBeenCalledWith(
      { batchId: 42, strategy: 'weighted_score' },
      expect.anything(),
    );
    expect(screen.getByText(/ST-07/)).toBeTruthy();
  });
  it.each(['nearest_feasible', 'pick_frequency'] as const)(
    'requests %s and preserves it on retry',
    async (strategy) => {
      createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
      recommendMock.mockRejectedValueOnce(new Error('Network unavailable')).mockResolvedValueOnce({
        batchId: 42,
        strategy,
        feasibleCount: 0,
        recommendations: [],
      });
      renderPage();
      fillValidFields();
      const selector = screen.getByLabelText('Recommendation strategy') as HTMLSelectElement;
      expect(selector.value).toBe('weighted_score');
      fireEvent.change(selector, { target: { value: strategy } });
      submit();
      fireEvent.click(
        await screen.findByRole('button', { name: /Retry recommendations for batch #42/i }),
      );
      await screen.findByText(/No suitable location is available/);
      expect(recommendMock).toHaveBeenCalledTimes(2);
      expect(recommendMock).toHaveBeenNthCalledWith(
        1,
        { batchId: 42, strategy },
        expect.anything(),
      );
      expect(recommendMock).toHaveBeenNthCalledWith(
        2,
        { batchId: 42, strategy },
        expect.anything(),
      );
      expect(createBatchMock).toHaveBeenCalledTimes(1);
    },
  );
  it('retries recommendations without creating a duplicate batch', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockRejectedValueOnce(new Error('Network unavailable')).mockResolvedValueOnce({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 0,
      recommendations: [],
    });
    renderPage();
    fillValidFields();
    submit();
    const retry = await screen.findByRole('button', {
      name: /Retry recommendations for batch #42/i,
    });
    fireEvent.click(retry);
    await waitFor(() => expect(recommendMock).toHaveBeenCalledTimes(2));
    expect(createBatchMock).toHaveBeenCalledTimes(1);
  });
  it('requires a non-blank reason to confirm an alternative location', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 2,
      recommendations: [
        {
          rank: 1,
          locationId: 7,
          locationVersion: 0,
          locationCode: 'ST-07',
          distanceMeters: 12,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
        {
          rank: 2,
          locationId: 8,
          locationVersion: 3,
          locationCode: 'ST-08',
          distanceMeters: 15,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
      ],
    });
    vi.mocked(confirmPlacement).mockResolvedValue({
      movementId: 1,
      batchId: 42,
      locationId: 8,
      locationCode: 'ST-08',
      status: 'placed',
      occupiedVolumeDm3: 10,
      occupiedWeightKg: 5,
      placedAt: '2026-11-25T19:08:34Z',
    });
    renderPage();
    fillValidFields();
    submit();
    fireEvent.click(await screen.findByRole('radio', { name: /ST-08/ }));
    const reason = screen.getByLabelText('Reason for choosing a different location (required)');
    const confirmButton = screen.getByRole<HTMLButtonElement>('button', {
      name: 'Confirm placement',
    });
    expect(confirmButton.disabled).toBe(true);
    fireEvent.change(reason, { target: { value: '   ' } });
    expect(confirmButton.disabled).toBe(true);
    expect(confirmPlacement).not.toHaveBeenCalled();
    fireEvent.change(reason, { target: { value: '  Easier access  ' } });
    expect(confirmButton.disabled).toBe(false);
    fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
    const confirmed = await screen.findByRole('button', { name: 'Placement confirmed' });
    expect((confirmed as HTMLButtonElement).disabled).toBe(true);
    expect(vi.mocked(confirmPlacement)).toHaveBeenCalledWith(
      {
        batchId: 42,
        locationId: 8,
        locationVersion: 3,
        strategy: 'weighted_score',
        recommendedLocationId: 7,
        overrideReason: 'Easier access',
      },
      expect.anything(),
    );
    fireEvent.click(confirmed);
    expect(vi.mocked(confirmPlacement)).toHaveBeenCalledTimes(1);
  });

  it('invalidates cached locations after successful placement', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 2,
      recommendations: [
        {
          rank: 1,
          locationId: 7,
          locationVersion: 0,
          locationCode: 'ST-07',
          distanceMeters: 12,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
        {
          rank: 2,
          locationId: 8,
          locationVersion: 3,
          locationCode: 'ST-08',
          distanceMeters: 15,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
      ],
    });
    vi.mocked(confirmPlacement).mockResolvedValue({
      movementId: 1,
      batchId: 42,
      locationId: 8,
      locationCode: 'ST-08',
      status: 'placed',
      occupiedVolumeDm3: 10,
      occupiedWeightKg: 5,
      placedAt: '2026-11-25T19:08:34Z',
    });
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    client.setQueryData(['locations', 1], []);
    client.setQueryData(['locations', 2], []);
    client.setQueryData(['unrelated'], []);
    renderPage(client);
    fillValidFields();
    submit();
    fireEvent.click(await screen.findByRole('radio', { name: /ST-08/ }));
    fireEvent.change(screen.getByLabelText('Reason for choosing a different location (required)'), {
      target: { value: '  Easier access  ' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
    const confirmed = await screen.findByRole('button', { name: 'Placement confirmed' });
    expect(confirmed).toBeTruthy();
    expect(client.getQueryState(['locations', 1])?.isInvalidated).toBe(true);
    expect(client.getQueryState(['locations', 2])?.isInvalidated).toBe(true);
    expect(client.getQueryState(['unrelated'])?.isInvalidated).toBe(false);
  });
  it('does not invalidate cached locations after rejected placement', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 2,
      recommendations: [
        {
          rank: 1,
          locationId: 7,
          locationVersion: 0,
          locationCode: 'ST-07',
          distanceMeters: 12,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
        {
          rank: 2,
          locationId: 8,
          locationVersion: 3,
          locationCode: 'ST-08',
          distanceMeters: 15,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
      ],
    });
    vi.mocked(confirmPlacement).mockRejectedValueOnce(new Error('STALE_RECOMMENDATION'));
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    client.setQueryData(['locations', 1], []);
    client.setQueryData(['locations', 2], []);
    client.setQueryData(['unrelated'], []);
    renderPage(client);
    fillValidFields();
    submit();
    fireEvent.click(await screen.findByRole('radio', { name: /ST-08/ }));
    fireEvent.change(screen.getByLabelText('Reason for choosing a different location (required)'), {
      target: { value: '  Easier access  ' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
    expect(await screen.findByText('Unable to confirm placement.')).toBeTruthy();
    expect(client.getQueryState(['locations', 1])?.isInvalidated).toBe(false);
    expect(client.getQueryState(['locations', 2])?.isInvalidated).toBe(false);
    expect(client.getQueryState(['unrelated'])?.isInvalidated).toBe(false);
  });
  it.each([false, true])(
    'refreshes a stale recommendation before confirmation (retry: %s)',
    async (retry) => {
      createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
      const first = {
        batchId: 42,
        strategy: 'weighted_score' as const,
        feasibleCount: 1,
        recommendations: [
          {
            rank: 1,
            locationId: 7,
            locationVersion: 0,
            locationCode: 'ST-07',
            distanceMeters: 12,
            explanation: 'Enough capacity',
            scoreBreakdown: null,
          },
        ],
      };
      recommendMock.mockResolvedValueOnce(first);
      if (retry) recommendMock.mockRejectedValueOnce(new Error('Temporary refresh failure'));
      recommendMock.mockResolvedValueOnce({
        ...first,
        recommendations: [{ ...first.recommendations[0], locationVersion: 1 }],
      });
      vi.mocked(confirmPlacement)
        .mockRejectedValueOnce(
          new ApiError(409, JSON.stringify({ message: 'STALE_RECOMMENDATION' })),
        )
        .mockResolvedValueOnce({
          movementId: 1,
          batchId: 42,
          locationId: 7,
          locationCode: 'ST-07',
          status: 'placed',
          occupiedVolumeDm3: 10,
          occupiedWeightKg: 5,
          placedAt: '2026-11-25T19:08:34Z',
        });
      renderPage();
      fillValidFields();
      submit();
      await screen.findByRole('radio', { name: /ST-07/ });
      fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
      if (retry) {
        expect(await screen.findByText('Unable to request recommendations.')).toBeTruthy();
        fireEvent.click(await screen.findByRole('button', { name: 'Refresh recommendations' }));
      }
      expect(await screen.findByText(/Recommendations refreshed/)).toBeTruthy();
      expect(screen.getByText('Recommendations are outdated')).toBeTruthy();
      expect(screen.queryByRole('button', { name: 'Refresh recommendations' })).toBeNull();
      expect(createBatchMock).toHaveBeenCalledTimes(1);
      expect(recommendMock).toHaveBeenCalledTimes(retry ? 3 : 2);
      expect(recommendMock).toHaveBeenLastCalledWith(
        { batchId: 42, strategy: 'weighted_score' },
        expect.anything(),
      );
      expect(vi.mocked(confirmPlacement)).toHaveBeenCalledTimes(1);
      expect(
        (screen.getByRole('button', { name: 'Confirm placement' }) as HTMLButtonElement).disabled,
      ).toBe(true);
      fireEvent.click(screen.getByRole('radio', { name: /ST-07/ }));
      fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
      await screen.findByRole('button', { name: 'Placement confirmed' });
      expect(vi.mocked(confirmPlacement)).toHaveBeenLastCalledWith(
        {
          batchId: 42,
          locationId: 7,
          locationVersion: 1,
          strategy: 'weighted_score',
          recommendedLocationId: 7,
        },
        expect.anything(),
      );
    },
  );
  it('blocks further confirmation when the batch is no longer awaiting placement', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 1,
      recommendations: [
        {
          rank: 1,
          locationId: 7,
          locationVersion: 0,
          locationCode: 'ST-07',
          distanceMeters: 12,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
      ],
    });
    vi.mocked(confirmPlacement).mockRejectedValueOnce(
      new ApiError(409, 'BATCH_NOT_AWAITING_PUTAWAY'),
    );
    renderPage();
    fillValidFields();
    submit();
    await screen.findByRole('radio', { name: /ST-07/ });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
    await screen.findByText(/This batch is no longer awaiting placement\. Check/);
    expect(screen.queryByRole('button', { name: 'Refresh recommendations' })).toBeNull();
    expect(
      (screen.getByRole('button', { name: 'Confirm placement' }) as HTMLButtonElement).disabled,
    ).toBe(true);
  });

  it('shows server placement details and resets the form for another batch', async () => {
    createBatchMock.mockResolvedValue({ id: 42 } as Awaited<ReturnType<typeof createBatch>>);
    recommendMock.mockResolvedValue({
      batchId: 42,
      strategy: 'weighted_score' as const,
      feasibleCount: 1,
      recommendations: [
        {
          rank: 1,
          locationId: 7,
          locationVersion: 0,
          locationCode: 'ST-07',
          distanceMeters: 12,
          explanation: 'Enough capacity',
          scoreBreakdown: null,
        },
      ],
    });
    vi.mocked(confirmPlacement).mockResolvedValue({
      movementId: 81,
      batchId: 42,
      locationId: 7,
      locationCode: 'ST-07',
      status: 'placed',
      occupiedVolumeDm3: 150,
      occupiedWeightKg: 75,
      placedAt: '2026-11-25T19:08:34Z',
    });
    renderPage();
    const firstCode = codeField().value;
    fillValidFields();
    submit();
    await screen.findByRole('radio', { name: /ST-07/ });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm placement' }));
    const card = await screen.findByRole('region', { name: 'Placement result' });
    for (const value of ['#42', '#81', 'ST-07', 'Placed', '150 dm³', '75 kg']) {
      expect(within(card).getByText(value)).toBeTruthy();
    }
    expect(card.querySelector('time')?.dateTime).toBe('2026-11-25T19:08:34Z');
    expect(screen.queryByRole('button', { name: 'Edit batch' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Get recommendation' })).toBeNull();
    fireEvent.click(within(card).getByRole('button', { name: 'Receive another batch' }));
    expect(screen.queryByRole('region', { name: 'Placement result' })).toBeNull();
    expect(screen.getByText('No recommendation yet')).toBeTruthy();
    expect((screen.getByRole('combobox', { name: /Product/ }) as HTMLSelectElement).value).toBe('');
    expect(codeField().value).toMatch(generatedCode);
    expect(codeField().value).not.toBe(firstCode);
    expect((screen.getByRole('spinbutton', { name: /Quantity/ }) as HTMLInputElement).value).toBe(
      '1',
    );
    expect((screen.getByLabelText(/Expiry date/) as HTMLInputElement).value).toBe('');
    expect(createBatchMock).toHaveBeenCalledTimes(1);
    expect(vi.mocked(confirmPlacement)).toHaveBeenCalledTimes(1);
    expect(
      (screen.getByRole('button', { name: 'Get recommendation' }) as HTMLButtonElement).disabled,
    ).toBe(false);
  });
});
