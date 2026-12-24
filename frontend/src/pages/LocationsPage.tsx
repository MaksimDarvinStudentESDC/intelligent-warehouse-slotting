import WarehouseStructurePanel from '../components/WarehouseStructurePanel';
import Select from '../components/ui/Select';
import Input from '../components/ui/Input';
import Card from '../components/ui/Card';
import Alert from '../components/ui/Alert';
import Spinner from '../components/ui/Spinner';
import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getLocations } from '../services/locationService';
import type { Location } from '../types/api';
import './LocationsPage.css';

const volume = new Intl.NumberFormat('en', { maximumFractionDigits: 3 });
const utilization = new Intl.NumberFormat('en', { style: 'percent', maximumFractionDigits: 2 });

const columns = [
  ['code', 'Location'],
  ['zone', 'Zone'],
  ['occupiedDm3', 'Occupied'],
  ['capacityDm3', 'Capacity'],
  ['freeSpace', 'Free space'],
] as const;
type SortKey = (typeof columns)[number][0];

const labels = new Intl.Collator('en', { numeric: true, sensitivity: 'base' });
const freeSpace = (location: Location) => Math.max(0, location.capacityDm3 - location.occupiedDm3);

export default function LocationsPage({ canManage = false }: { canManage?: boolean }) {
  const [id, setId] = useState('1');
  const [zone, setZone] = useState('');
  const [onlyFreeSpace, setOnlyFreeSpace] = useState(false);
  const [sort, setSort] = useState<{ key: SortKey; descending: boolean }>({
    key: 'code',
    descending: false,
  });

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
  function sortValue(location: Location): string | number {
    if (sort.key === 'zone') {
      return byZone.get(location.zoneId)?.label ?? `Zone ${location.zoneId}`;
    }
    if (sort.key === 'freeSpace') return freeSpace(location);
    return location[sort.key];
  }

  const visibleLocations = locations
    .filter(
      (location) =>
        (!selectedZone || String(location.zoneId) === selectedZone) &&
        (!onlyFreeSpace || freeSpace(location) > 0),
    )
    .sort((a, b) => {
      const first = sortValue(a);
      const second = sortValue(b);
      const difference =
        typeof first === 'number' && typeof second === 'number'
          ? first - second
          : labels.compare(String(first), String(second));
      return (
        difference * (sort.descending ? -1 : 1) || labels.compare(a.code, b.code) || a.id - b.id
      );
    });

  function changeSort(key: SortKey) {
    setSort((previous) => ({
      key,
      descending: key === previous.key && !previous.descending,
    }));
  }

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
          <label className="ui-label ui-check" htmlFor="only-free-space">
            <input
              id="only-free-space"
              type="checkbox"
              checked={onlyFreeSpace}
              onChange={(e) => setOnlyFreeSpace(e.target.checked)}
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
                  {columns.map(([key, label]) => (
                    <th
                      key={key}
                      scope="col"
                      className="locations-sort-header"
                      aria-sort={
                        sort.key === key
                          ? sort.descending
                            ? 'descending'
                            : 'ascending'
                          : undefined
                      }
                    >
                      <button
                        type="button"
                        className="locations-sort"
                        onClick={() => changeSort(key)}
                      >
                        {label}
                        <span aria-hidden="true">
                          {sort.key === key ? (sort.descending ? '↓' : '↑') : '↕'}
                        </span>
                      </button>
                    </th>
                  ))}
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
                    <td>{freeSpace(l).toFixed(1)} dm³</td>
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
