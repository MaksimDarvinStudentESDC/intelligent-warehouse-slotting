import { useState, type FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import Alert from '../components/ui/Alert';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import { api } from '../services/apiClient';
import './ClassificationPage.css';

type ClassificationResult = {
  runId: number;
  windowStart: string;
  windowEnd: string;
  abcAShare: number;
  abcBShare: number;
  forecastDays?: number | null;
  products: {
    productId: number;
    sku: string;
    abcClass: string;
    xyzClass: string | null;
    xyzNote: string | null;
    note: string | null;
    movementCount: number;
    cv: number | null;
    forecast?: { dailyUnits: number; proximityShare: number } | null;
  }[];
};

const columns = [
  ['sku', 'SKU'],
  ['abcClass', 'ABC'],
  ['xyzClass', 'XYZ'],
  ['movementCount', 'Picks'],
  ['cv', 'CV'],
] as const;
type SortKey = (typeof columns)[number][0];
const abcOptions = [
  { value: '', label: 'All ABC classes' },
  ...['A', 'B', 'C'].map((value) => ({ value, label: value })),
];
const xyzOptions = [
  { value: '', label: 'All XYZ classes' },
  ...['X', 'Y', 'Z'].map((value) => ({ value, label: value })),
  { value: 'insufficient', label: 'Insufficient data' },
];

const forecastUnits = new Intl.NumberFormat('en', { maximumFractionDigits: 4 });
const percent = new Intl.NumberFormat('en', { style: 'percent', maximumFractionDigits: 1 });

export default function ClassificationPage() {
  const [abcFilter, setAbcFilter] = useState('');
  const [xyzFilter, setXyzFilter] = useState('');
  const [sortKey, setSortKey] = useState<SortKey>('sku');
  const [descending, setDescending] = useState(false);
  const [formError, setFormError] = useState('');
  const run = useMutation({
    mutationFn: (data: Record<string, string | number>) =>
      api<ClassificationResult>('/classifications/run', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
  });

  const visibleProducts = (run.data?.products ?? [])
    .filter(
      (item) =>
        (!abcFilter || item.abcClass === abcFilter) &&
        (!xyzFilter || (item.xyzClass ?? 'insufficient') === xyzFilter),
    )
    .sort((a, b) => {
      const first = a[sortKey];
      const second = b[sortKey];
      if (first === null || second === null)
        return Number(first === null) - Number(second === null);
      const difference =
        typeof first === 'number' && typeof second === 'number'
          ? first - second
          : String(first).localeCompare(String(second), 'en', { numeric: true });
      return difference * (descending ? -1 : 1);
    });

  function changeSort(key: SortKey) {
    setDescending(key === sortKey && !descending);
    setSortKey(key);
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (run.isPending) return;
    const form = new FormData(event.currentTarget);
    const windowStart = String(form.get('windowStart'));
    const forecastDays = String(form.get('forecastDays') ?? '');
    const windowEnd = String(form.get('windowEnd'));
    const aTenths = Math.round(Number(form.get('a')) * 10);
    const bTenths = Math.round(Number(form.get('b')) * 10);
    if (windowEnd < windowStart) {
      setFormError('End date must be on or after the start date.');
      return;
    }
    if (aTenths + bTenths >= 1000) {
      setFormError('The A and B shares must add up to less than 100%.');
      return;
    }
    setFormError('');
    run.mutate({
      warehouseId: Number(form.get('warehouseId')),
      windowStart,
      windowEnd,
      abcAShare: aTenths / 1000,
      abcBShare: bTenths / 1000,
      ...(forecastDays ? { forecastDays: Number(forecastDays) } : {}),
    });
  }

  return (
    <>
      <h1>ABC/XYZ classification</h1>
      <Card className="panel">
        <form onSubmit={submit}>
          <fieldset disabled={run.isPending}>
            <Input
              id="class-warehouse"
              name="warehouseId"
              label="Warehouse ID"
              type="number"
              min={1}
              step={1}
              defaultValue={1}
              required
            />
            <Input id="class-start" name="windowStart" label="Start date" type="date" required />
            <Input id="class-end" name="windowEnd" label="End date" type="date" required />
            <Input
              id="class-a"
              name="a"
              label="ABC share A (%)"
              type="number"
              min={0.1}
              max={99.9}
              step={0.1}
              defaultValue={80}
              required
            />
            <Input
              id="class-b"
              name="b"
              label="ABC share B (%)"
              type="number"
              min={0.1}
              max={99.9}
              step={0.1}
              defaultValue={15}
              required
            />
            <Input
              id="class-forecast-days"
              name="forecastDays"
              label="Forecast horizon (days, optional)"
              type="number"
              min={1}
              max={90}
              step={1}
            />
            <p className="hint">
              Enter 1–90 days to forecast demand from the last seven days of the selected history
              window.
            </p>
            <p className="hint">
              Class C uses the remaining share. XYZ requires demand on at least two dates.
            </p>
            <Button type="submit" loading={run.isPending}>
              Run classification
            </Button>
          </fieldset>
        </form>
        {formError && <Alert tone="error">{formError}</Alert>}
        {!formError && run.isError && <Alert tone="error">{run.error.message}</Alert>}
      </Card>
      {run.data && (
        <Card className="panel">
          <h2>Run #{run.data.runId}</h2>
          <p>
            {run.data.windowStart} to {run.data.windowEnd} · A {percent.format(run.data.abcAShare)}{' '}
            · B {percent.format(run.data.abcBShare)} · C{' '}
            {percent.format(1 - run.data.abcAShare - run.data.abcBShare)}
          </p>
          {run.data.forecastDays != null && (
            <p>
              Forecast for the {run.data.forecastDays} days after {run.data.windowEnd}. Each day
              uses the same estimated demand.
            </p>
          )}
          {run.data.products.length === 0 ? (
            <p>No active products in this warehouse.</p>
          ) : (
            <>
              <Select
                id="class-filter-abc"
                label="ABC class"
                value={abcFilter}
                onChange={(event) => setAbcFilter(event.target.value)}
                options={abcOptions}
              />
              <Select
                id="class-filter-xyz"
                label="XYZ class"
                value={xyzFilter}
                onChange={(event) => setXyzFilter(event.target.value)}
                options={xyzOptions}
              />
              {visibleProducts.length === 0 && (
                <p role="status">No products match these filters.</p>
              )}
              <div
                className="tablewrap"
                role="region"
                aria-label="Product classification results"
                tabIndex={0}
              >
                <table>
                  <thead>
                    <tr>
                      {columns.map(([key, label]) => (
                        <th
                          key={key}
                          scope="col"
                          aria-sort={
                            key === sortKey ? (descending ? 'descending' : 'ascending') : undefined
                          }
                        >
                          <button
                            type="button"
                            className="classification-sort"
                            onClick={() => changeSort(key)}
                          >
                            {label}
                            {key === sortKey && (
                              <span aria-hidden="true"> {descending ? '↓' : '↑'}</span>
                            )}
                          </button>
                        </th>
                      ))}
                      {run.data.forecastDays != null && (
                        <>
                          <th scope="col">Forecast units/day</th>
                          <th scope="col">Forecast total (units)</th>
                        </>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {visibleProducts.map((item) => (
                      <tr key={item.productId}>
                        <th scope="row">{item.sku}</th>
                        <td>
                          {item.abcClass}
                          {item.note === 'no data' && ' (no data)'}
                        </td>
                        <td>{item.xyzClass ?? item.xyzNote ?? '—'}</td>
                        <td>{item.movementCount}</td>
                        <td>{item.cv ?? '—'}</td>
                        {run.data?.forecastDays != null && (
                          <>
                            <td>
                              {item.forecast
                                ? forecastUnits.format(item.forecast.dailyUnits)
                                : 'Insufficient history'}
                            </td>
                            <td>
                              {item.forecast
                                ? forecastUnits.format(
                                    item.forecast.dailyUnits * run.data.forecastDays,
                                  )
                                : '—'}
                            </td>
                          </>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </Card>
      )}
    </>
  );
}
