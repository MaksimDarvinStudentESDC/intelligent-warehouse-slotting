import type { Run } from '../types/experiment';
export const terminal = (runs: Run[]) =>
  runs.length > 0 && runs.every((r) => ['completed', 'failed'].includes(r.status));
export default function ExperimentProgress({ runs }: { runs: Run[] }) {
  const completed = runs.filter((r) => r.status === 'completed').length;
  const failed = runs.filter((r) => r.status === 'failed').length;
  const invalid = runs.filter((r) => r.status === 'completed' && r.is_valid === false).length;
  return (
    <section>
      <h2>Execution progress</h2>
      <p role="status">
        {completed} / {runs.length} completed · {failed} failed · {invalid} invalid
      </p>
      <progress aria-label="Finished runs" max={runs.length || 1} value={completed + failed} />
      <details>
        <summary>Scenario statuses</summary>
        <ul>
          {runs.map((r) => (
            <li key={r.id}>
              {r.name}: {r.status}
              {r.is_valid === false ? ' (invalid)' : ''}
              {r.error_message ? ` — ${r.error_message}` : ''}
            </li>
          ))}
        </ul>
      </details>
    </section>
  );
}
