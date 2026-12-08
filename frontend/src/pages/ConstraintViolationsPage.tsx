import { useState, type FormEvent } from 'react';
import { useQuery } from '@tanstack/react-query';
import { api } from '../services/apiClient';
import Alert from '../components/ui/Alert';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import Spinner from '../components/ui/Spinner';
import './MovementHistoryPage.css';

type Report = {
  content: {
    id: number;
    batchId: number;
    batchCode: string;
    locationId: number;
    locationCode: string;
    category: string;
    reason: string;
    occurredAt: string;
  }[];
  hasNext: boolean;
};

const categories = [
  { value: '', label: 'All categories' },
  { value: 'CAPACITY', label: 'Capacity' },
  { value: 'DIMENSIONS', label: 'Dimensions' },
  { value: 'COMPATIBILITY', label: 'Compatibility' },
  { value: 'LOCATION', label: 'Location' },
  { value: 'SHELF_LIFE', label: 'Shelf life' },
  { value: 'OTHER', label: 'Other' },
];

export default function ConstraintViolationsPage() {
  const [filters, setFilters] = useState({ warehouse: 1, from: '', to: '', category: '' });
  const [page, setPage] = useState(0);
  const [error, setError] = useState('');
  const report = useQuery({
    queryKey: ['constraint-violations', filters, page],
    queryFn: () => {
      const params = new URLSearchParams({ page: String(page) });
      if (filters.from) params.set('from', new Date(filters.from + 'T00:00:00').toISOString());
      if (filters.to) {
        const nextDay = new Date(filters.to + 'T00:00:00');
        nextDay.setDate(nextDay.getDate() + 1);
        params.set('until', nextDay.toISOString());
      }
      if (filters.category) params.set('category', filters.category);
      return api<Report>(`/warehouses/${filters.warehouse}/violations?${params}`);
    },
  });

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const from = String(form.get('from'));
    const to = String(form.get('to'));
    if (from && to && from > to) {
      setError('End date must be on or after the start date.');
      return;
    }
    setError('');
    setPage(0);
    setFilters({
      warehouse: Number(form.get('warehouse')),
      from,
      to,
      category: String(form.get('category')),
    });
  }

  return (
    <>
      <h1>Constraint violations</h1>
      <p className="lead">
        Hard-constraint violations recorded when placement confirmation was rejected.
      </p>
      <Card className="panel">
        <form onSubmit={apply} className="movement-filters">
          <div className="movement-filter-grid">
            <Input
              id="violation-warehouse"
              name="warehouse"
              label="Warehouse ID"
              type="number"
              min={1}
              defaultValue={1}
              required
            />
            <Input id="violation-from" name="from" label="Date from" type="date" />
            <Input id="violation-to" name="to" label="Date to" type="date" />
            <Select id="violation-category" name="category" label="Category" options={categories} />
          </div>
          <p>Dates are inclusive and use your local timezone.</p>
          <Button type="submit">Apply filters</Button>
        </form>
        {error && <Alert tone="error">{error}</Alert>}
      </Card>
      <Card className="panel">
        <h2>Results for warehouse #{filters.warehouse}</h2>
        {report.isPending ? (
          <Spinner label="Loading violations…" />
        ) : report.isError ? (
          <Alert tone="error">Unable to load constraint violations.</Alert>
        ) : (
          <>
            {report.data.content.length === 0 ? (
              <p role="status">
                {page === 0
                  ? 'No constraint violations found for these filters.'
                  : 'No results on this page.'}
              </p>
            ) : (
              <div
                className="tablewrap"
                tabIndex={0}
                role="region"
                aria-label="Constraint violations"
              >
                <table>
                  <thead>
                    <tr>
                      {['Occurred at', 'Batch', 'Location', 'Category', 'Reason'].map((label) => (
                        <th key={label} scope="col">
                          {label}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {report.data.content.map((entry) => (
                      <tr key={entry.id}>
                        <td>
                          <time dateTime={entry.occurredAt}>
                            {new Date(entry.occurredAt).toLocaleString()}
                          </time>
                        </td>
                        <td>
                          {entry.batchCode} (#{entry.batchId})
                        </td>
                        <td>
                          {entry.locationCode} (#{entry.locationId})
                        </td>
                        <td>
                          {categories.find((category) => category.value === entry.category)
                            ?.label ?? entry.category}
                        </td>
                        <td>{entry.reason}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {(page > 0 || report.data.hasNext) && (
              <nav className="movement-pagination" aria-label="Violation report pages">
                <Button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
                  Previous
                </Button>
                <span>Page {page + 1}</span>
                <Button
                  type="button"
                  disabled={!report.data.hasNext}
                  onClick={() => setPage(page + 1)}
                >
                  Next
                </Button>
              </nav>
            )}
          </>
        )}
      </Card>
    </>
  );
}
