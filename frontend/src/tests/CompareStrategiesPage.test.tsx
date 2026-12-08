import { afterEach, describe, expect, it } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import ExperimentProgress, { terminal } from '../components/ExperimentProgress';
import ExperimentResultsTable, { formatMetric } from '../components/ExperimentResultsTable';
import type { Comparison, Observation, Run } from '../types/experiment';
afterEach(cleanup);
describe('Experiment UI', () => {
  it('distinguishes undefined metrics from zero', () => {
    expect(formatMetric(null)).toBe('N/A');
    expect(formatMetric(0)).toBe('0');
  });
  it('counts completed and failed runs', () => {
    const runs: Run[] = [
      {
        id: 1,
        name: 'S1',
        seed: 1,
        kind: 'ordinary',
        status: 'completed',
        is_valid: true,
        error_message: null,
      },
      {
        id: 2,
        name: 'S2',
        seed: 6,
        kind: 'high_utilization',
        status: 'failed',
        is_valid: false,
        error_message: 'test error',
      },
    ];
    expect(terminal(runs)).toBe(true);
    expect(terminal([])).toBe(false);
    render(<ExperimentProgress runs={runs} />);
    expect(screen.getByText('1 / 2 completed · 1 failed · 0 invalid')).toBeTruthy();
  });
  const row: Observation = {
    scenario: { type: 'S1', seed: 1, scale: 'MICRO', purpose: 'TUNING', startDate: [2026, 1, 1] },
    strategy: 'nearest_feasible',
    metrics: {
      kpi1: null,
      kpi2: 0,
      kpi3: 20,
      kpi4: 0,
      si1: null,
      si2: null,
      accepted: 0,
      rejected: 10,
      rejectedVolume: 100,
      shortLifeCount: 0,
      runtimeMs: 0,
      checkpointUtilization: { 1: 20 },
    },
  };
  it('does not present tuning as failed validation', () => {
    render(<ExperimentResultsTable rows={[row]} />);
    expect(screen.getByText('Not evaluated — validation required.')).toBeTruthy();
  });
  it('highlights a regression against the affected baseline only', () => {
    const stats = (mean: number) => ({ SI1: { mean, sampleSd: 1, count: 10 } });
    const comparison: Comparison = {
      valid: true,
      outcome: 'PARTIALLY_ACHIEVED',
      notes: ['S3 SI1 worse than pick_frequency'],
      statistics: {
        S1: { nearest_feasible: {}, pick_frequency: {}, weighted_score: {} },
        S2: { nearest_feasible: {}, pick_frequency: {}, weighted_score: {} },
        S3: { nearest_feasible: stats(40), pick_frequency: stats(60), weighted_score: stats(58) },
      },
    };
    render(
      <ExperimentResultsTable
        rows={[
          { ...row, scenario: { ...row.scenario, purpose: 'VALIDATION', type: 'S3', seed: 121 } },
        ]}
        comparison={comparison}
      />,
    );
    expect(screen.getByText('-2 · Worse').tagName).toBe('MARK');
    expect(screen.getByText('18').tagName).toBe('TD');
  });
});
