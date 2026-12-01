import Input from '../components/ui/Input';
import Card from '../components/ui/Card';
import Alert from '../components/ui/Alert';
import Spinner from '../components/ui/Spinner';
import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getLocations } from '../services/locationService';

export default function LocationsPage() {
  const [id, setId] = useState('1');
  const [onlyFreeSpace, setOnlyFreeSpace] = useState(false);

  const q = useQuery({
    queryKey: ['locations', id],
    queryFn: () => getLocations(Number(id)),
    enabled: Number(id) > 0,
  });

  const locations = q.data ?? [];
  const visibleLocations = onlyFreeSpace
    ? locations.filter((l) => l.capacityDm3 - l.occupiedDm3 > 0)
    : locations;

  return (
    <>
      <div className="eyebrow">WAREHOUSE / STORAGE</div>

      <h1>Storage locations</h1>

      <p className="lead">Live capacity data from the warehouse API.</p>

      <Card className="panel">
        <Input
          id="warehouse"
          label="Warehouse ID"
          type="number"
          min="1"
          value={id}
          onChange={(e) => setId(e.target.value)}
        />

        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            flexWrap: 'wrap',
            gap: '12px',
            margin: '16px 0',
          }}
        >
          <label
            htmlFor="only-free-space"
            style={{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' }}
          >
            <input
              id="only-free-space"
              type="checkbox"
              checked={onlyFreeSpace}
              onChange={(e) => setOnlyFreeSpace(e.target.checked)}
              style={{ width: '18px', height: '18px', margin: 0, accentColor: '#0e7490' }}
            />
            Only cells with free space
          </label>
          {q.isSuccess && (
            <span role="status">
              Showing {visibleLocations.length} of {locations.length} locations
            </span>
          )}
        </div>

        {q.isPending ? (
          <Spinner label="Loading locations…" />
        ) : q.isError ? (
          <Alert tone="error">{q.error.message}</Alert>
        ) : locations.length === 0 ? (
          <p>No active locations found.</p>
        ) : visibleLocations.length === 0 ? (
          <p>No locations with free space found.</p>
        ) : (
          <div
            className="tablewrap"
            tabIndex={0}
            role="region"
            aria-label="Warehouse storage locations"
          >
            <table>
              <thead>
                <tr>
                  <th scope="col">Location</th>
                  <th scope="col">Zone</th>
                  <th scope="col">Occupied</th>
                  <th scope="col">Capacity</th>
                  <th scope="col">Free space</th>
                </tr>
              </thead>

              <tbody>
                {visibleLocations.map((l) => (
                  <tr key={l.id}>
                    <td>
                      <strong>{l.code}</strong>
                    </td>
                    <td>{l.zoneId}</td>
                    <td>{l.occupiedDm3} dm³</td>
                    <td>{l.capacityDm3} dm³</td>
                    <td>{Math.max(0, l.capacityDm3 - l.occupiedDm3).toFixed(1)} dm³</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </>
  );
}
