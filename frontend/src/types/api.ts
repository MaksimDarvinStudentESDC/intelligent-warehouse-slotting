export type Batch = {
  id: number;
  batchCode: string;
  quantity: number;
  volumeDm3: number;
  weightKg: number;
  receivingDate: string;
  expiryDate: string | null;
  warehouseId?: number;
  productId?: number;
  productName?: string;
  productSku?: string;
  status: string;
};
export type Location = {
  id: number;
  code: string;
  zoneId: number;
  zoneName?: string;
  capacityDm3: number;
  occupiedDm3: number;
  maxWeightKg: number;
  distanceToReceivingM: number;
  distanceToPickingM: number;
  distanceToShippingM: number;
  active: boolean;
};
export type RecommendationStrategy = 'nearest_feasible' | 'pick_frequency' | 'weighted_score';
export interface ScoreBreakdown {
  distance: number;
  classification: number;
  expiry: number;
  utilization: number;
  distanceContribution: number;
  classificationContribution: number;
  expiryContribution: number;
  utilizationContribution: number;
  total: number;
  classificationMissing: boolean;
  expiryUnknown: boolean;
}
export type Recommendation = {
  rank: number;
  locationId: number;
  locationCode: string;
  distanceMeters: number;
  explanation: string;
  scoreBreakdown: ScoreBreakdown | null;
  locationVersion: number;
  freeVolumeDm3?: number;
  freeWeightKg?: number;
  remainingVolumeDm3?: number;
  remainingWeightKg?: number;
};
export type RecommendationResult = {
  batchId: number;
  strategy: RecommendationStrategy;
  feasibleCount: number;
  recommendations: Recommendation[];
};
export type CreateBatch = {
  productId: number;
  batchCode: string;
  quantity: number;
  receivingDate: string;
  expiryDate: string | null;
};

export interface PlacementRequest {
  batchId: number;
  locationId: number;
  locationVersion: number;
  strategy?: RecommendationStrategy;
  recommendedLocationId?: number;
  overrideReason?: string;
  forecastDays?: number;
}

export interface PlacementResponse {
  movementId: number;
  batchId: number;
  locationId: number;
  locationCode: string;
  status: string;
  occupiedVolumeDm3: number;
  occupiedWeightKg: number;
  placedAt: string;
}

export interface StockMovementResponse {
  id: number;
  warehouseId: number;
  batchId: number;
  batchCode: string;
  productId: number;
  productName?: string;
  fromLocationId: number | null;
  fromLocationCode: string | null;
  toLocationId: number;
  toLocationCode: string;
  movementType: string;
  performedBy: number;
  performedAt: string;
  isOverride?: boolean;
  overrideReason?: string | null;
}

export interface MovementHistoryPageResponse {
  content: StockMovementResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
