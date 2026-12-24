import { api } from './apiClient';

export type ProductDetailsInput = {
  sku: string;
  name: string;
  lengthMm: number;
  widthMm: number;
  heightMm: number;
  unitWeightKg: number;
  compatibilityGroupId: number | null;
  shelfLifeDays: number | null;
  outboundFlow: 'PICKING' | 'SHIPPING';
};

export type CatalogProduct = ProductDetailsInput & {
  id: number;
  warehouseId: number;
  unitVolumeDm3: number;
  archived: boolean;
};

export type CompatibilityGroup = { id: number; code: string; name: string };

export const getCompatibilityGroups = (warehouseId: number) =>
  api<CompatibilityGroup[]>(`/warehouses/${warehouseId}/compatibility-groups`);

export const getProductCatalog = () => api<CatalogProduct[]>('/products/catalog');

export const updateCatalogProduct = (id: number, data: ProductDetailsInput) =>
  api<CatalogProduct>(`/products/${id}`, { method: 'PUT', body: JSON.stringify(data) });

export const archiveCatalogProduct = (id: number) =>
  api<CatalogProduct>(`/products/${id}/archive`, { method: 'POST' });

export async function createCatalogProduct(
  warehouseId: number,
  details: ProductDetailsInput,
): Promise<CatalogProduct> {
  const saved = await api<
    Pick<CatalogProduct, 'id' | 'sku' | 'name' | 'unitVolumeDm3' | 'unitWeightKg'>
  >('/products', {
    method: 'POST',
    body: JSON.stringify({ warehouseId, ...details }),
  });
  return { ...details, warehouseId, ...saved, archived: false };
}
