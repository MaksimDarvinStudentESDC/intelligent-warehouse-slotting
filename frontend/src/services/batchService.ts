import { api } from './apiClient';
import type {
  Batch,
  CreateBatch,
  RecommendationResult,
  RecommendationStrategy,
} from '../types/api';
export const createBatch = (data: CreateBatch) =>
  api<Batch>('/batches', { method: 'POST', body: JSON.stringify(data) });
export const recommend = ({
  batchId,
  strategy,
  forecastDays,
}: {
  batchId: number;
  strategy: RecommendationStrategy;
  forecastDays?: number;
}) =>
  api<RecommendationResult>(
    `/recommendations/batches/${batchId}?strategy=${encodeURIComponent(strategy)}` +
      (forecastDays === undefined ? '' : `&forecastDays=${forecastDays}`),
  );

export const getActiveProducts = () =>
  api<{ id: number; sku: string; name: string }[]>('/products');
