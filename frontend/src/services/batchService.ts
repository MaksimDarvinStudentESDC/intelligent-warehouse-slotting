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
}: {
  batchId: number;
  strategy: RecommendationStrategy;
}) =>
  api<RecommendationResult>(
    `/recommendations/batches/${batchId}?strategy=${encodeURIComponent(strategy)}`,
  );
