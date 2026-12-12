import { api } from './apiClient';
import type {
  ExperimentRequest,
  ExperimentSummary,
  ExperimentStatus,
  Observation,
  Comparison,
} from '../types/experiment';
export const listExperiments = ({ signal }: { signal?: AbortSignal } = {}) =>
  api<ExperimentSummary[]>('/experiments', { signal });
export const createExperiment = (body: ExperimentRequest) =>
  api<{ id: number }>('/experiments', { method: 'POST', body: JSON.stringify(body) });
export const getExperiment = (id: number) => api<ExperimentStatus>(`/experiments/${id}`);
export const getExperimentResults = (id: number) =>
  api<Observation[]>(`/experiments/${id}/results`);
export const getComparison = (id: number, signal?: AbortSignal) =>
  api<Comparison>(`/experiments/${id}/comparison`, { signal });
