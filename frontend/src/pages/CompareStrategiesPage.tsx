import { useState, type FormEvent } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useAuth } from '../context/AuthContext';
import {
  listExperiments,
  createExperiment,
  getExperiment,
  getExperimentResults,
  getComparison,
} from '../services/experimentService';
import { describeApiError } from '../services/apiClient';
import type { Scale, Purpose } from '../types/experiment';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import Button from '../components/ui/Button';
import Alert from '../components/ui/Alert';
import ExperimentProgress, { terminal } from '../components/ExperimentProgress';
import ExperimentResultsTable from '../components/ExperimentResultsTable';
import './CompareStrategiesPage.css';
const sizes = {
  MICRO: [5, 5, 10],
  SMALL: [50, 100, 200],
  MEDIUM: [200, 500, 1000],
  LARGE: [1000, 5000, 10000],
};
export default function CompareStrategiesPage() {
  const { user } = useAuth();
  const canCreate = user?.role === 'planner' || user?.role === 'manager';
  const client = useQueryClient();
  const [id, setId] = useState<number | null>(null);
  const [name, setName] = useState('Warehouse experiment');
  const [scale, setScale] = useState<Scale>('MICRO');
  const [purpose, setPurpose] = useState<Purpose>('TUNING');
  const [date, setDate] = useState('2026-01-01');
  const [version, setVersion] = useState('local-test');
  const history = useQuery({ queryKey: ['experiments'], queryFn: listExperiments, retry: false });
  const active = id ?? history.data?.[0]?.id ?? null;
  const status = useQuery({
    queryKey: ['experiment', active],
    queryFn: () => getExperiment(active!),
    enabled: active !== null,
    retry: false,
    refetchInterval: (q) => (q.state.data && terminal(q.state.data.runs) ? false : 2000),
  });
  const finished = !!status.data && terminal(status.data.runs);
  const results = useQuery({
    queryKey: ['experiment-results', active],
    queryFn: () => getExperimentResults(active!),
    enabled: active !== null && finished,
    retry: false,
  });
  const comparison = useQuery({
    queryKey: ['experiment-comparison', active],
    queryFn: () => getComparison(active!),
    enabled: active !== null && finished,
    retry: false,
  });
  const create = useMutation({
    mutationFn: createExperiment,
    onSuccess: (r) => {
      setId(r.id);
      void client.invalidateQueries({ queryKey: ['experiments'] });
    },
  });
  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!canCreate || create.isPending || !name.trim() || !version.trim() || !date) return;
    create.mutate({
      name: name.trim(),
      scale,
      purpose,
      startDate: date,
      implementationVersion: version.trim(),
    });
  }
  const errors = [
    history.error,
    status.error,
    results.error,
    comparison.error,
    create.error,
  ].filter(Boolean);
  return (
    <div className="experiment-page">
      <div className="eyebrow">WAREHOUSE / EXPERIMENTS</div>
      <h1>Compare strategies</h1>
      <p className="lead">
        Run reproducible synthetic experiments and compare placement strategies.
      </p>
      {errors.map((e, i) => (
        <Alert key={i} tone="error" title="Experiment request failed">
          {describeApiError(e, 'Check backend logs and retry.').message}
        </Alert>
      ))}
      {canCreate && (
        <Card className="panel">
          <h2>New experiment</h2>
          <form onSubmit={submit}>
            <div className="experiment-grid">
              <Input
                id="experiment-name"
                label="Experiment name"
                required
                maxLength={128}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
              <Select
                id="experiment-scale"
                label="Dataset scale"
                value={scale}
                onChange={(e) => setScale(e.target.value as Scale)}
                options={Object.keys(sizes).map((value) => ({ value, label: value }))}
              />
              <Select
                id="experiment-purpose"
                label="Purpose"
                value={purpose}
                onChange={(e) => setPurpose(e.target.value as Purpose)}
                options={[
                  { value: 'TUNING', label: 'TUNING' },
                  { value: 'VALIDATION', label: 'VALIDATION' },
                ]}
              />
              <Input
                id="experiment-date"
                label="Simulation start date"
                type="date"
                required
                value={date}
                onChange={(e) => setDate(e.target.value)}
              />
              <Input
                id="experiment-version"
                label="Implementation version"
                required
                maxLength={64}
                value={version}
                onChange={(e) => setVersion(e.target.value)}
              />
            </div>
            <p>
              {sizes[scale].join(' / ')} locations / products / arrivals per scenario ·{' '}
              {purpose === 'TUNING' ? 15 : 30} scenarios · 3 strategies
            </p>
            {purpose === 'VALIDATION' && (
              <Alert tone="warning">
                Use validation only after tuning and configuration freeze.
              </Alert>
            )}
            <Button
              type="submit"
              loading={create.isPending}
              disabled={!name.trim() || !version.trim() || !date}
            >
              Run experiment
            </Button>
          </form>
        </Card>
      )}
      <Card className="panel">
        <h2>Experiment history</h2>
        <Button
          variant="secondary"
          onClick={() => {
            void history.refetch();
            if (active !== null) {
              void status.refetch();
              if (finished) {
                void results.refetch();
                void comparison.refetch();
              }
            }
          }}
        >
          Refresh
        </Button>
        {history.isPending ? (
          <p>Loading experiments…</p>
        ) : !history.data?.length ? (
          <p>No experiments found.</p>
        ) : (
          <Select
            id="experiment-history"
            label="Select experiment"
            value={String(active)}
            onChange={(e) => setId(Number(e.target.value))}
            options={history.data.map((r) => ({
              value: String(r.id),
              label: `#${r.id} — ${r.name}`,
            }))}
          />
        )}
      </Card>
      {status.data && (
        <Card className="panel">
          <h2>
            #{status.data.experiment.id} — {status.data.experiment.name}
          </h2>
          <ExperimentProgress runs={status.data.runs} />
          <details>
            <summary>Saved protocol</summary>
            <pre>{status.data.experiment.protocol}</pre>
          </details>
        </Card>
      )}
      {finished && (
        <Card className="panel">
          {results.isPending ? (
            <p>Loading results…</p>
          ) : (
            <ExperimentResultsTable
              key={active}
              rows={results.data ?? []}
              comparison={comparison.data}
            />
          )}
        </Card>
      )}
    </div>
  );
}
