import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Alert from './ui/Alert';
import Button from './ui/Button';
import Card from './ui/Card';
import Input from './ui/Input';
import Select from './ui/Select';
import Spinner from './ui/Spinner';
import {
  getWarehouseStructure,
  saveStorageLocation,
  saveStorageZone,
  type AccessTier,
  type LocationInput,
} from '../services/warehouseStructureService';

const tiers = [
  { value: 'FAST', label: 'Fast' },
  { value: 'MIDDLE', label: 'Middle' },
  { value: 'REMAINING', label: 'Remaining' },
];

const locationFields = [
  ['capacityDm3', 'Volume capacity (dm³)', '0.001', '0.001', 999999999.999],
  ['maxWeightKg', 'Weight limit (kg)', '0.001', '0.001', 999999999.999],
  ['maxLengthMm', 'Max length (mm)', '1', '1', 2147483647],
  ['maxWidthMm', 'Max width (mm)', '1', '1', 2147483647],
  ['maxHeightMm', 'Max height (mm)', '1', '1', 2147483647],
  ['distanceToReceivingM', 'Distance to receiving (m)', '0', '0.01', 99999999.99],
  ['distanceToPickingM', 'Distance to picking (m)', '0', '0.01', 99999999.99],
  ['distanceToShippingM', 'Distance to shipping (m)', '0', '0.01', 99999999.99],
] as const;

export default function WarehouseStructurePanel({ warehouseId }: { warehouseId: number }) {
  const client = useQueryClient();
  const key = ['warehouse-structure', warehouseId] as const;
  const query = useQuery({ queryKey: key, queryFn: () => getWarehouseStructure(warehouseId) });
  const [zoneId, setZoneId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [zoneRevision, setZoneRevision] = useState(0);
  const [locationRevision, setLocationRevision] = useState(0);
  const zone = query.data?.zones.find((item) => String(item.id) === zoneId);
  const location = query.data?.locations.find((item) => String(item.id) === locationId);
  const [draftVersion, setDraftVersion] = useState<number>();
  const zoneMutation = useMutation({
    mutationFn: (form: FormData) =>
      saveStorageZone(warehouseId, zone?.id ?? null, {
        code: String(form.get('code')),
        name: String(form.get('name')),
        tierToPicking: form.get('picking') as AccessTier,
        tierToShipping: form.get('shipping') as AccessTier,
      }),
    onSuccess: async (saved) => {
      await client.invalidateQueries({ queryKey: key });
      setZoneId(String(saved.id));
      setZoneRevision((value) => value + 1);
    },
  });
  const locationMutation = useMutation({
    mutationFn: (form: FormData) => {
      const limits = Object.fromEntries(
        locationFields.map(([key]) => [key, Number(form.get(key))]),
      );
      const input = {
        ...limits,
        code: String(form.get('code')),
        zoneId: Number(form.get('zoneId')),
        active: form.has('active'),
        version: draftVersion,
      } as LocationInput;
      return saveStorageLocation(warehouseId, location?.id ?? null, input);
    },
    onSuccess: async (saved) => {
      await Promise.all([
        client.invalidateQueries({ queryKey: key }),
        client.invalidateQueries({ queryKey: ['locations'] }),
      ]);
      setLocationId(String(saved.id));
      setDraftVersion(saved.version);
      setLocationRevision((value) => value + 1);
    },
  });

  function submitZone(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    zoneMutation.mutate(new FormData(event.currentTarget));
  }

  function submitLocation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    locationMutation.mutate(new FormData(event.currentTarget));
  }

  if (query.isPending) return <Spinner label="Loading warehouse structure…" />;
  if (query.isError) return <Alert tone="error">{query.error.message}</Alert>;

  return (
    <>
      <Card className="panel">
        <h2>Manage storage zones</h2>
        <Select
          id="manage-zone"
          label="Storage zone"
          value={zoneId}
          disabled={zoneMutation.isPending}
          options={[
            { value: '', label: 'New zone' },
            ...query.data.zones.map((item) => ({
              value: String(item.id),
              label: `${item.code} — ${item.name}`,
            })),
          ]}
          onChange={(event) => {
            setZoneId(event.target.value);
            zoneMutation.reset();
          }}
        />
        <form key={`${zoneId}-${zoneRevision}`} onSubmit={submitZone}>
          <fieldset disabled={zoneMutation.isPending}>
            <Input
              id="zone-code"
              name="code"
              label="Zone code"
              required
              maxLength={32}
              defaultValue={zone?.code}
            />
            <Input
              id="zone-name"
              name="name"
              label="Zone name"
              required
              maxLength={128}
              defaultValue={zone?.name}
            />
            <Select
              id="zone-picking"
              name="picking"
              label="Picking access"
              options={tiers}
              defaultValue={zone?.tierToPicking}
            />
            <Select
              id="zone-shipping"
              name="shipping"
              label="Shipping access"
              options={tiers}
              defaultValue={zone?.tierToShipping}
            />
            <Button type="submit">{zone ? 'Save zone' : 'Create zone'}</Button>
          </fieldset>
        </form>
        {zoneMutation.isError && <Alert tone="error">{zoneMutation.error.message}</Alert>}
        {zoneMutation.isSuccess && <Alert tone="success">Zone saved.</Alert>}
      </Card>
      <Card className="panel">
        <h2>Manage locations</h2>
        {!query.data.zones.length ? (
          <p>Create a storage zone before adding a location.</p>
        ) : (
          <>
            <Select
              id="manage-location"
              label="Storage location"
              value={locationId}
              disabled={locationMutation.isPending}
              options={[
                { value: '', label: 'New location' },
                ...query.data.locations.map((item) => ({
                  value: String(item.id),
                  label: item.active ? item.code : `${item.code} (inactive)`,
                })),
              ]}
              onChange={(event) => {
                const selected = query.data.locations.find(
                  (item) => String(item.id) === event.target.value,
                );
                setLocationId(event.target.value);
                setDraftVersion(selected?.version);
                locationMutation.reset();
              }}
            />
            <form key={`${locationId}-${locationRevision}`} onSubmit={submitLocation}>
              <fieldset disabled={locationMutation.isPending}>
                <Input
                  id="location-code"
                  name="code"
                  label="Location code"
                  required
                  maxLength={32}
                  defaultValue={location?.code}
                />
                <Select
                  id="location-zone"
                  name="zoneId"
                  label="Storage zone for location"
                  required
                  defaultValue={location ? String(location.zoneId) : ''}
                  options={[
                    { value: '', label: 'Select a storage zone' },
                    ...query.data.zones.map((item) => ({
                      value: String(item.id),
                      label: item.code,
                    })),
                  ]}
                />
                {locationFields.map(([key, label, min, step, max]) => (
                  <Input
                    key={key}
                    id={key}
                    name={key}
                    label={label}
                    type="number"
                    min={min}
                    max={max}
                    step={step}
                    required
                    defaultValue={location?.[key]}
                  />
                ))}
                <label className="ui-label ui-check">
                  <input name="active" type="checkbox" defaultChecked={location?.active ?? true} />
                  Active
                </label>
                <div>
                  <Button type="submit">{location ? 'Save location' : 'Create location'}</Button>
                </div>
              </fieldset>
            </form>
            {locationMutation.isError && (
              <Alert tone="error">{locationMutation.error.message}</Alert>
            )}
            {locationMutation.isError && location && (
              <Button
                type="button"
                onClick={async () => {
                  const refreshed = await query.refetch();
                  if (refreshed.isError) return;
                  setDraftVersion(
                    refreshed.data?.locations.find((item) => item.id === location.id)?.version,
                  );
                  setLocationRevision((value) => value + 1);
                  locationMutation.reset();
                }}
              >
                Reload location
              </Button>
            )}
            {locationMutation.isSuccess && <Alert tone="success">Location saved.</Alert>}
          </>
        )}
      </Card>
    </>
  );
}
