import { useState } from 'react';
import SortableHeader from './ui/SortableHeader';
import { sortRows, useTableSort } from '../utils/tableSort';
import {
  strategies,
  strategyNames,
  type Observation,
  type Comparison,
  type Metrics,
} from '../types/experiment';
export const formatMetric = (v: number | null | undefined) =>
  v == null ? 'N/A' : v.toLocaleString('en-US', { maximumFractionDigits: 2 });
const metrics: [keyof Metrics, string][] = [
  ['kpi1', 'KPI1 distance (m) ↓'],
  ['kpi2', 'KPI2 relocations ↓'],
  ['kpi3', 'KPI3 utilization (%) ↑'],
  ['kpi4', 'KPI4 violations ↓'],
  ['si1', 'SI1 short life in FAST (%) ↑'],
  ['si2', 'SI2 explained (%) ↑'],
  ['accepted', 'Accepted'],
  ['rejected', 'Rejected'],
  ['rejectedVolume', 'Rejected volume (dm³)'],
  ['shortLifeCount', 'Short-life batches'],
  ['runtimeMs', 'Runtime (ms)'],
];
export default function ExperimentResultsTable({
  rows,
  comparison,
}: {
  rows: Observation[];
  comparison?: Comparison;
}) {
  const [selected, setSelected] = useState('');
  const { sort, changeSort } = useTableSort<'checkpoint' | (typeof strategies)[number]>(
    'checkpoint',
  );
  const keys = [...new Set(rows.map((r) => `${r.scenario.type} / ${r.scenario.seed}`))];
  const key = keys.includes(selected) ? selected : keys[0];
  const group = rows.filter((r) => `${r.scenario.type} / ${r.scenario.seed}` === key);
  const byStrategy = strategies.map((s) => group.find((r) => r.strategy === s));
  const checkpoints = sortRows(
    [...new Set(group.flatMap((r) => Object.keys(r.metrics.checkpointUtilization)))],
    sort,
    (checkpoint, column) =>
      column === 'checkpoint'
        ? Number(checkpoint)
        : group.find((r) => r.strategy === column)?.metrics.checkpointUtilization[checkpoint],
    (a, b) => Number(a) - Number(b),
  );
  const tuning = rows[0]?.scenario.purpose === 'TUNING';
  if (!rows.length) return <p>No completed results yet.</p>;
  return (
    <section>
      <h2>Strategy results</h2>
      <div className="ui-field">
        <label className="ui-label" htmlFor="experiment-scenario">
          Scenario / seed
        </label>
        <select
          className="ui-input"
          id="experiment-scenario"
          value={key}
          onChange={(e) => setSelected(e.target.value)}
        >
          {keys.map((k) => (
            <option key={k}>{k}</option>
          ))}
        </select>
      </div>
      <div className="experiment-scroll" role="region" aria-label="Scenario metrics" tabIndex={0}>
        <table>
          <thead>
            <tr>
              <th>Metric</th>
              {strategies.map((s) => (
                <th key={s}>{strategyNames[s]}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {metrics.map(([k, label]) => (
              <tr key={k}>
                <th scope="row">{label}</th>
                {byStrategy.map((r, i) => (
                  <td key={strategies[i]}>
                    {formatMetric(r?.metrics[k] as number | null | undefined)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <h3>Checkpoint utilization (%)</h3>
      <div
        className="experiment-scroll"
        role="region"
        aria-label="Checkpoint utilization"
        tabIndex={0}
      >
        <table>
          <thead>
            <tr>
              <SortableHeader
                column="checkpoint"
                label="Checkpoint"
                sort={sort}
                onSort={changeSort}
              />
              {strategies.map((s) => (
                <SortableHeader
                  key={s}
                  column={s}
                  label={strategyNames[s]}
                  sort={sort}
                  onSort={changeSort}
                />
              ))}
            </tr>
          </thead>
          <tbody>
            {checkpoints.map((cp) => (
              <tr key={cp}>
                <th scope="row">{cp}</th>
                {byStrategy.map((r, i) => (
                  <td key={strategies[i]}>{formatMetric(r?.metrics.checkpointUtilization[cp])}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <h2>Validation comparison</h2>
      {tuning ? (
        <p>Not evaluated — validation required.</p>
      ) : comparison ? (
        <>
          <p role="status">
            {comparison.valid
              ? comparison.outcome.replaceAll('_', ' ')
              : 'Not evaluated — incomplete or invalid validation set.'}
          </p>
          {comparison.notes.map((n, i) => (
            <p key={i}>{n}</p>
          ))}
          {Object.entries(comparison.statistics).map(([type, stats]) => (
            <div key={type}>
              <h3>{type} — mean ± sample SD</h3>
              <div
                className="experiment-scroll"
                role="region"
                aria-label={`${type} validation metrics`}
                tabIndex={0}
              >
                <table>
                  <thead>
                    <tr>
                      <th>Metric</th>
                      {strategies.map((s) => (
                        <th key={s}>{strategyNames[s]}</th>
                      ))}
                      <th>Δ vs B1</th>
                      <th>Δ vs B2</th>
                    </tr>
                  </thead>
                  <tbody>
                    {[...new Set(strategies.flatMap((s) => Object.keys(stats[s] ?? {})))].map(
                      (m) => {
                        const a = stats.weighted_score?.[m]?.mean;
                        return (
                          <tr key={m}>
                            <th>{m}</th>
                            {strategies.map((s) => {
                              const v = stats[s]?.[m];
                              return (
                                <td key={s}>
                                  {formatMetric(v?.mean)} ± {formatMetric(v?.sampleSd)} (n=
                                  {v?.count ?? 0})
                                </td>
                              );
                            })}
                            {(['nearest_feasible', 'pick_frequency'] as const).map((s) => {
                              const b = stats[s]?.[m]?.mean;
                              const worse = comparison.notes.includes(
                                `${type} ${m} worse than ${s}`,
                              );
                              return (
                                <td key={s}>
                                  {worse ? (
                                    <mark>
                                      {formatMetric(a == null || b == null ? null : a - b)} · Worse
                                    </mark>
                                  ) : (
                                    formatMetric(a == null || b == null ? null : a - b)
                                  )}
                                </td>
                              );
                            })}
                          </tr>
                        );
                      },
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          ))}
        </>
      ) : (
        <p>Comparison unavailable.</p>
      )}
      <p className="ui-hint">
        N/A means the metric is undefined or unavailable. Δ = optimized mean − baseline mean.
      </p>
    </section>
  );
}
