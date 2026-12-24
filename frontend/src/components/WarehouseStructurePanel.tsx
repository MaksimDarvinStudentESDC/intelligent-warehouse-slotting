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
  type ZoneInput,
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
  const [newLocationZoneId, setNewLocationZoneId] = useState('');
  const [zoneRevision, setZoneRevision] = useState(0);
  const [locationRevision, setLocationRevision] = useState(0);
  const zone = query.data?.zones.find((item) => String(item.id) === zoneId);
  const location = query.data?.locations.find((item) => String(item.id) === locationId);
  const [draftVersion, setDraftVersion] = useState<number>();
  const editingZone = zoneId !== '';
  const editingLocation = locationId !== '';
  const unavailableZone = editingZone && !zone;
  const unavailableLocation = editingLocation && (!location || draftVersion === undefined);

  const zoneMutation = useMutation({
    mutationFn: ({ id, input }: { id: number | null; input: ZoneInput }) =>
      saveStorageZone(warehouseId, id, input),
    onSuccess: async (saved, { id }) => {
      await client.invalidateQueries({ queryKey: key });
      // A create must never silently turn the next submission into an update.
      setZoneId(id === null ? '' : String(saved.id));
      setZoneRevision((value) => value + 1);
    },
  });
  const locationMutation = useMutation({
    mutationFn: ({ id, input }: { id: number | null; input: LocationInput }) =>
      saveStorageLocation(warehouseId, id, input),
    onSuccess: async (saved, { id }) => {
      await Promise.all([
        client.invalidateQueries({ queryKey: key }),
        client.invalidateQueries({ queryKey: ['locations'] }),
      ]);
      if (id === null) {
        setLocationId('');
        setDraftVersion(undefined);
        // Keep only the zone for convenient sequential creation.
        setNewLocationZoneId(String(saved.zoneId));
      } else {
        setLocationId(String(saved.id));
        setDraftVersion(saved.version);
      }
      setLocationRevision((value) => value + 1);
    },
  });

  function selectZone(id: string) {
    setZoneId(id);
    zoneMutation.reset();
  }

  function selectLocation(id: string) {
    const selected = query.data?.locations.find((item) => String(item.id) === id);
    setLocationId(id);
    setDraftVersion(selected?.version);
    locationMutation.reset();
  }

  function submitZone(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (zoneMutation.isPending || unavailableZone) return;
    const form = new FormData(event.currentTarget);
    zoneMutation.mutate({
      id: editingZone ? Number(zoneId) : null,
      input: {
        code: String(form.get('code')),
        name: String(form.get('name')),
        tierToPicking: form.get('picking') as AccessTier,
        tierToShipping: form.get('shipping') as AccessTier,
      },
    });
  }

  function submitLocation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (locationMutation.isPending || unavailableLocation) return;
    const form = new FormData(event.currentTarget);
    const limits = Object.fromEntries(locationFields.map(([key]) => [key, Number(form.get(key))]));
    const input = {
      ...limits,
      code: String(form.get('code')),
      zoneId: Number(form.get('zoneId')),
      active: form.has('active'),
      ...(editingLocation ? { version: draftVersion } : {}),
    } as LocationInput;
    locationMutation.mutate({ id: editingLocation ? Number(locationId) : null, input });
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
          hint={
            unavailableZone
              ? undefined
              : zone
                ? `Editing ${zone.code}. Saving updates this existing zone.`
                : 'Creating a new zone.'
          }
          error={
            unavailableZone
              ? 'Selected zone is no longer available. Choose New zone or another zone.'
              : undefined
          }
          options={[
            { value: '', label: 'New zone' },
            ...(unavailableZone ? [{ value: zoneId, label: 'Unavailable zone' }] : []),
            ...query.data.zones.map((item) => ({
              value: String(item.id),
              label: `${item.code} — ${item.name}`,
            })),
          ]}
          onChange={(event) => selectZone(event.target.value)}
        />
        <form key={`${zoneId}-${zoneRevision}`} onSubmit={submitZone}>
          <fieldset disabled={zoneMutation.isPending || unavailableZone}>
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
          </fieldset>
          <div>
            <Button type="submit" disabled={unavailableZone} loading={zoneMutation.isPending}>
              {editingZone ? 'Save zone changes' : 'Create zone'}
            </Button>{' '}
            {editingZone && (
              <Button
                type="button"
                variant="secondary"
                disabled={zoneMutation.isPending}
                onClick={() => selectZone('')}
              >
                Cancel editing zone
              </Button>
            )}
          </div>
        </form>
        {zoneMutation.isError && <Alert tone="error">{zoneMutation.error.message}</Alert>}
        {zoneMutation.isSuccess && (
          <Alert tone="success">
            {zoneMutation.variables.id === null
              ? `Zone ${zoneMutation.data.code} created. Ready to create another zone.`
              : `Zone ${zoneMutation.data.code} updated.`}
          </Alert>
        )}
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
              hint={
                unavailableLocation
                  ? undefined
                  : location
                    ? `Editing ${location.code}. Saving updates this existing location.`
                    : 'Creating a new location.'
              }
              error={
                unavailableLocation
                  ? 'Selected location is unavailable or has no version. Choose New location or select it again.'
                  : undefined
              }
              options={[
                { value: '', label: 'New location' },
                ...(editingLocation && !location
                  ? [{ value: locationId, label: 'Unavailable location' }]
                  : []),
                ...query.data.locations.map((item) => ({
                  value: String(item.id),
                  label: item.active ? item.code : `${item.code} (inactive)`,
                })),
              ]}
              onChange={(event) => selectLocation(event.target.value)}
            />
            <form key={`${locationId}-${locationRevision}`} onSubmit={submitLocation}>
              <fieldset disabled={locationMutation.isPending || unavailableLocation}>
                <Input
                  id="location-code"
                  name="code"
                  label="Location code"
                  required
                  maxLength={32}
                  defaultValue={location?.code}
                />
                <Select
                  id="manage-location-zone"
                  name="zoneId"
                  label="Storage zone for location"
                  required
                  defaultValue={
                    location
                      ? String(location.zoneId)
                      : query.data.zones.some((item) => String(item.id) === newLocationZoneId)
                        ? newLocationZoneId
                        : ''
                  }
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
              </fieldset>
              <div>
                <Button
                  type="submit"
                  disabled={unavailableLocation}
                  loading={locationMutation.isPending}
                >
                  {editingLocation ? 'Save location changes' : 'Create location'}
                </Button>{' '}
                {editingLocation && (
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={locationMutation.isPending}
                    onClick={() => selectLocation('')}
                  >
                    Cancel editing location
                  </Button>
                )}
              </div>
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
            {locationMutation.isSuccess && (
              <Alert tone="success">
                {locationMutation.variables.id === null
                  ? `Location ${locationMutation.data.code} created. Ready to create another location.`
                  : `Location ${locationMutation.data.code} updated.`}
              </Alert>
            )}
          </>
        )}
      </Card>
    </>
  );
}
