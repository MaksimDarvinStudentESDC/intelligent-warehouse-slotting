import { api } from './apiClient';

export type AccessTier = 'FAST' | 'MIDDLE' | 'REMAINING';

export type ZoneInput = {
  code: string;
  name: string;
  tierToPicking: AccessTier;
  tierToShipping: AccessTier;
};

export type LocationInput = {
  code: string;
  zoneId: number;
  capacityDm3: number;
  maxWeightKg: number;
  maxLengthMm: number;
  maxWidthMm: number;
  maxHeightMm: number;
  distanceToReceivingM: number;
  distanceToPickingM: number;
  distanceToShippingM: number;
  active: boolean;
  version?: number;
};

type Zone = ZoneInput & { id: number };
type Location = LocationInput & { id: number; version: number };
type Structure = { zones: Zone[]; locations: Location[] };

export const getWarehouseStructure = (warehouseId: number) =>
  api<Structure>(`/warehouses/${warehouseId}/structure`);

export const saveStorageZone = (warehouseId: number, id: number | null, data: ZoneInput) =>
  api<Zone>(`/warehouses/${warehouseId}/structure/zones${id === null ? '' : `/${id}`}`, {
    method: id === null ? 'POST' : 'PUT',
    body: JSON.stringify(data),
  });

export const saveStorageLocation = (warehouseId: number, id: number | null, data: LocationInput) =>
  api<Location>(`/warehouses/${warehouseId}/structure/locations${id === null ? '' : `/${id}`}`, {
    method: id === null ? 'POST' : 'PUT',
    body: JSON.stringify(data),
  });
