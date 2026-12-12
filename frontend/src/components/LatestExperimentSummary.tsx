import { useQuery } from '@tanstack/react-query';
import { getComparison, listExperiments } from '../services/experimentService';
import { strategies, strategyNames } from '../types/experiment';
import Alert from './ui/Alert';
import Card from './ui/Card';
import Button from './ui/Button';
import Spinner from './ui/Spinner';

const metrics = [
  ['KPI1', 'KPI1 · Distance (m)'],
  ['KPI2', 'KPI2 · Relocations'],
  ['KPI3', 'KPI3 · Utilization (%)'],
  ['KPI4', 'KPI4 · Violations'],
] as const;
const format = new Intl.NumberFormat('en', { maximumFractionDigits: 2 });

export default function LatestExperimentSummary() {
  const history = useQuery({
    queryKey: ['experiments'],
    queryFn: () => listExperiments({ signal: AbortSignal.timeout(15000) }),
    retry: false,
  });
  // The API orders experiments newest first and assigns an outcome after validation finishes.
  const latest = history.data?.find((experiment) => experiment.outcome_level != null);
  const comparison = useQuery({
    queryKey: ['experiment-comparison', latest?.id],
    queryFn: () => getComparison(latest!.id, AbortSignal.timeout(15000)),
    enabled: latest !== undefined,
    retry: false,
  });

  return (
    <Card className="panel">
      <h2>Latest completed validation experiment</h2>
      {latest && (
        <p>
          #{latest.id} — {latest.name}
        </p>
      )}
      {history.isError || comparison.isError ? (
        <Alert tone="error" title="Unable to load experiment metrics">
          <Button
            variant="secondary"
            onClick={() => void (history.isError ? history.refetch() : comparison.refetch())}
          >
            Retry loading metrics
          </Button>
        </Alert>
      ) : history.isPending || (latest && comparison.isPending) ? (
        <Spinner label="Loading experiment metrics…" />
      ) : !latest ? (
        <p>No completed validation experiments yet.</p>
      ) : !comparison.data?.valid ? (
        <p>This experiment has no valid comparison results.</p>
      ) : (
        <>
          <p>Outcome: {comparison.data.outcome.replaceAll('_', ' ').toLowerCase()}</p>
          <div className="tablewrap" tabIndex={0} role="region" aria-label="Experiment KPI summary">
            <table>
              <caption>Mean results by scenario and strategy</caption>
              <thead>
                <tr>
                  <th scope="col">Scenario</th>
                  <th scope="col">Metric</th>
                  {strategies.map((key) => (
                    <th key={key} scope="col">
                      {strategyNames[key]}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {Object.entries(comparison.data.statistics).flatMap(([scenario, results]) =>
                  metrics.map(([key, label]) => (
                    <tr key={`${scenario}-${key}`}>
                      <td>{scenario}</td>
                      <th scope="row">{label}</th>
                      {strategies.map((strategy) => {
                        const value = results[strategy]?.[key]?.mean;
                        return (
                          <td key={strategy}>{value == null ? 'N/A' : format.format(value)}</td>
                        );
                      })}
                    </tr>
                  )),
                )}
              </tbody>
            </table>
          </div>
        </>
      )}
    </Card>
  );
}
