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

export const getProductCatalog = () => api<CatalogProduct[]>('/products/catalog');

export const updateCatalogProduct = (id: number, data: ProductDetailsInput) =>
  api<CatalogProduct>(`/products/${id}`, { method: 'PUT', body: JSON.stringify(data) });

export const archiveCatalogProduct = (id: number) =>
  api<CatalogProduct>(`/products/${id}/archive`, { method: 'POST' });
