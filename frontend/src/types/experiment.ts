export type Scale = 'MICRO' | 'SMALL' | 'MEDIUM' | 'LARGE';
export type Purpose = 'TUNING' | 'VALIDATION';
export type ScenarioType = 'S1' | 'S2' | 'S3';
export const strategies = ['nearest_feasible', 'pick_frequency', 'weighted_score'] as const;
export type Strategy = (typeof strategies)[number];
export const strategyNames: Record<Strategy, string> = {
  nearest_feasible: 'B1 — Nearest feasible',
  pick_frequency: 'B2 — Pick frequency',
  weighted_score: 'Optimized — Weighted score',
};
export interface ExperimentRequest {
  name: string;
  scale: Scale;
  purpose: Purpose;
  startDate: string;
  implementationVersion: string;
}
export interface ExperimentSummary {
  id: number;
  name: string;
  created_at?: string;
  locked_at: string | null;
  outcome_level: string | null;
}
export interface Run {
  id: number;
  name: string;
  seed: number;
  kind: string;
  status: string;
  is_valid: boolean | null;
  error_message: string | null;
}
export interface ExperimentStatus {
  experiment: ExperimentSummary & { protocol: string };
  runs: Run[];
}
export interface Metrics {
  kpi1: number | null;
  kpi2: number;
  kpi3: number | null;
  kpi4: number;
  si1: number | null;
  si2: number | null;
  accepted: number;
  rejected: number;
  rejectedVolume: number;
  shortLifeCount: number;
  runtimeMs: number;
  checkpointUtilization: Record<string, number>;
}
export interface Observation {
  scenario: {
    type: ScenarioType;
    scale: Scale;
    purpose: Purpose;
    seed: number;
    startDate: string | number[];
  };
  strategy: Strategy;
  metrics: Metrics;
}
export interface Statistics {
  mean: number | null;
  sampleSd: number | null;
  count: number;
}
export interface Comparison {
  statistics: Record<ScenarioType, Record<Strategy, Record<string, Statistics>>>;
  outcome: string;
  valid: boolean;
  notes: string[];
}
