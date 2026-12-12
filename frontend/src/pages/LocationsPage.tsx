import WarehouseStructurePanel from '../components/WarehouseStructurePanel';
import Select from '../components/ui/Select';
import Input from '../components/ui/Input';
import Card from '../components/ui/Card';
import Alert from '../components/ui/Alert';
import Spinner from '../components/ui/Spinner';
import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getLocations } from '../services/locationService';

const volume = new Intl.NumberFormat('en', { maximumFractionDigits: 3 });
const utilization = new Intl.NumberFormat('en', { style: 'percent', maximumFractionDigits: 2 });

export default function LocationsPage({ canManage = false }: { canManage?: boolean }) {
  const [id, setId] = useState('1');
  const [zone, setZone] = useState('');
  const [onlyFreeSpace, setOnlyFreeSpace] = useState(false);

  const q = useQuery({
    queryKey: ['locations', id],
    queryFn: () => getLocations(Number(id)),
    enabled: Number(id) > 0,
  });

  const locations = q.data ?? [];
  const byZone = new Map<number, { label: string; occupied: number; capacity: number }>();
  let totalOccupied = 0;
  let totalCapacity = 0;
  for (const location of locations) {
    const totals = byZone.get(location.zoneId) ?? {
      label: location.zoneName ?? `Zone ${location.zoneId}`,
      occupied: 0,
      capacity: 0,
    };
    totals.occupied += location.occupiedDm3;
    totals.capacity += location.capacityDm3;
    byZone.set(location.zoneId, totals);
    totalOccupied += location.occupiedDm3;
    totalCapacity += location.capacityDm3;
  }
  const zoneIds = [...byZone.keys()].sort((a, b) => a - b);
  const selectedZone = zoneIds.some((zoneId) => String(zoneId) === zone) ? zone : '';
  const visibleLocations = locations.filter(
    (location) =>
      (!selectedZone || String(location.zoneId) === selectedZone) &&
      (!onlyFreeSpace || location.capacityDm3 > location.occupiedDm3),
  );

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
          onChange={(e) => {
            setId(e.target.value);
            setZone('');
          }}
        />

        {q.isSuccess && locations.length > 0 && (
          <>
            <h2>Warehouse utilization</h2>
            <div
              className="tablewrap"
              tabIndex={0}
              role="region"
              aria-label="Warehouse utilization"
            >
              <table>
                <thead>
                  <tr>
                    <th scope="col">Scope</th>
                    <th scope="col">Occupied (dm³)</th>
                    <th scope="col">Capacity (dm³)</th>
                    <th scope="col">Utilization</th>
                  </tr>
                </thead>
                <tbody>
                  {[
                    { label: 'Warehouse total', occupied: totalOccupied, capacity: totalCapacity },
                    ...zoneIds.map((id) => byZone.get(id)!),
                  ].map(({ label, occupied, capacity }) => (
                    <tr key={label}>
                      <th scope="row">{label}</th>
                      <td>{volume.format(occupied)}</td>
                      <td>{volume.format(capacity)}</td>
                      <td>{capacity > 0 ? utilization.format(occupied / capacity) : 'N/A'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Select
              id="location-zone"
              label="Storage zone"
              value={selectedZone}
              onChange={(e) => setZone(e.target.value)}
              options={[
                { value: '', label: 'All zones' },
                ...zoneIds.map((id) => ({ value: String(id), label: byZone.get(id)!.label })),
              ]}
            />
          </>
        )}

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
          <p>No locations match these filters.</p>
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
                    <td>{byZone.get(l.zoneId)?.label}</td>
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
      {canManage && Number(id) > 0 && <WarehouseStructurePanel key={id} warehouseId={Number(id)} />}
    </>
  );
}
