import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { MapPinned } from 'lucide-react';
import Button from '../components/ui/Button';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import Card from '../components/ui/Card';
import Alert from '../components/ui/Alert';
import RecommendationCard from '../components/RecommendationCard';
import PlacementSuccessCard from '../components/PlacementSuccessCard';
import { createBatch, getActiveProducts, recommend } from '../services/batchService';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';
import { confirmPlacement } from '../services/placementService';
import type { RecommendationResult, RecommendationStrategy } from '../types/api';

const strategyLabels: Record<RecommendationStrategy, string> = {
  weighted_score: 'Optimized — Weighted Score',
  nearest_feasible: 'B1 — Nearest Feasible',
  pick_frequency: 'B2 — Pick Frequency',
};

const placementReasons: Record<string, string> = {
  LOCATION_INACTIVE: 'The selected location is inactive.',
  NOT_STORAGE_LOCATION: 'The selected location is no longer a storage location.',
  INSUFFICIENT_VOLUME: 'The selected location has insufficient free volume.',
  INSUFFICIENT_WEIGHT_CAPACITY: 'The selected location has insufficient weight capacity.',
  DIMENSIONS_EXCEEDED: 'The batch exceeds the selected location’s dimensions.',
  INCOMPATIBLE_PRODUCTS: 'The selected location contains incompatible products.',
};

const schema = z.object({
  productId: z
    .string()
    .trim()
    .min(1, 'Select a product.')
    .refine(
      (value) => /^\d+$/.test(value) && Number.isSafeInteger(Number(value)) && Number(value) > 0,
      'Select a valid product.',
    ),
  batchCode: z.string().trim().min(1, 'Batch code is required.'),
  quantity: z
    .string()
    .refine(
      (value) =>
        /^\d+$/.test(value) &&
        Number.isSafeInteger(Number(value)) &&
        Number(value) >= 1 &&
        Number(value) <= 9999,
      'Quantity must be a whole number between 1 and 9999.',
    ),
  expiry: z.string(),
});

type FormValues = z.infer<typeof schema>;

function localToday(): string {
  const date = new Date();
  const yyyy = date.getFullYear();
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}`;
}

export default function ReceiveBatchPage() {
  const queryClient = useQueryClient();
  const [conflict, setConflict] = useState<{
    title: string;
    message: string;
    terminal: boolean;
    refreshed: boolean;
  } | null>(null);
  const [forecastHorizon, setForecastHorizon] = useState('');
  const [strategy, setStrategy] = useState<RecommendationStrategy>('weighted_score');
  const [error, setError] = useState<{ title: string; message: string } | null>(null);
  const [result, setResult] = useState<RecommendationResult | null>(null);
  const [overrideReason, setOverrideReason] = useState('');
  const [selection, setSelection] = useState<number | null>(null);
  const [createdBatchId, setCreatedBatchId] = useState<number | null>(null);
  const products = useQuery({ queryKey: ['active-products'], queryFn: getActiveProducts });
  const batchMutation = useMutation({ mutationFn: createBatch });
  const recommendationMutation = useMutation({ mutationFn: recommend });
  const placementMutation = useMutation({
    mutationFn: confirmPlacement,
    retry: false,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['locations'] });
      void queryClient.invalidateQueries({ queryKey: ['movements'] });
    },
  });
  const today = localToday();

  const {
    register,
    handleSubmit,
    reset,
    setFocus,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { productId: '', batchCode: '', quantity: '1', expiry: '' },
  });

  const forecastDays =
    strategy === 'weighted_score' && forecastHorizon ? Number(forecastHorizon) : undefined;

  async function requestRecommendations(batchId: number, refresh = false) {
    try {
      const recommendations = await recommendationMutation.mutateAsync({
        batchId,
        strategy,
        ...(forecastDays === undefined ? {} : { forecastDays }),
      });
      setResult(recommendations);
      setOverrideReason('');
      setSelection(refresh ? null : (recommendations.recommendations[0]?.locationId ?? null));
      setConflict((current) => (refresh && current ? { ...current, refreshed: true } : null));
      setError(null);
    } catch (cause) {
      setError(describeApiError(cause, 'Unable to request recommendations.'));
    }
  }

  async function submit(values: FormValues) {
    if (
      pending ||
      createdBatchId !== null ||
      placementMutation.isPending ||
      placementMutation.isSuccess
    )
      return;
    if (
      forecastDays !== undefined &&
      (!Number.isInteger(forecastDays) || forecastDays < 1 || forecastDays > 90)
    ) {
      setError({
        title: 'Invalid forecast horizon',
        message: 'Enter a whole number between 1 and 90 days.',
      });
      return;
    }
    placementMutation.reset();
    setConflict(null);
    setError(null);
    setResult(null);
    setSelection(null);
    // Never reuse a previously created batch for a newly submitted form.
    setCreatedBatchId(null);
    if (values.expiry && values.expiry < localToday()) {
      setError({
        title: 'Batch has expired',
        message: 'The expiry date has passed. Check the date on the packaging.',
      });
      return;
    }
    try {
      const batch = await batchMutation.mutateAsync({
        productId: Number(values.productId),
        batchCode: values.batchCode.trim(),
        quantity: Number(values.quantity),
        receivingDate: localToday(),
        expiryDate: values.expiry || null,
      });
      setCreatedBatchId(batch.id);
      await requestRecommendations(batch.id);
    } catch (cause) {
      setError(describeApiError(cause, 'Unable to register the batch.'));
    }
  }

  const pending = batchMutation.isPending || recommendationMutation.isPending;
  const blockedByConflict = conflict !== null && !conflict.refreshed;
  const selected = result?.recommendations.find((item) => item.locationId === selection);
  const recommendedLocationId = result?.recommendations[0]?.locationId;
  const needsReason = selected !== undefined && selected.locationId !== recommendedLocationId;
  const placed = placementMutation.isSuccess;

  function receiveAnotherBatch() {
    placementMutation.reset();
    batchMutation.reset();
    recommendationMutation.reset();
    setConflict(null);
    setError(null);
    setResult(null);
    setSelection(null);
    setOverrideReason('');
    setCreatedBatchId(null);
    setStrategy('weighted_score');
    setForecastHorizon('');
    reset();
    // Focus after the disabled fieldset has been enabled again.
    requestAnimationFrame(() => setFocus('productId'));
  }

  async function confirm() {
    if (
      !result ||
      !selected ||
      (needsReason && !overrideReason.trim()) ||
      pending ||
      placementMutation.isPending ||
      placed ||
      blockedByConflict
    )
      return;
    setError(null);
    setConflict(null);
    try {
      await placementMutation.mutateAsync({
        batchId: result.batchId,
        locationId: selected.locationId,
        locationVersion: selected.locationVersion,
        strategy: result.strategy,
        ...(forecastDays === undefined ? {} : { forecastDays }),
        recommendedLocationId,
        ...(needsReason ? { overrideReason: overrideReason.trim() } : {}),
      });
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 409) {
        const reason = apiErrorReason(cause.message);
        const terminal = [
          'BATCH_NOT_AWAITING_PUTAWAY',
          'BATCH_EXPIRED',
          'WAREHOUSE_MISMATCH',
        ].includes(reason);
        const notice = describeApiError(cause, 'Unable to confirm placement.');
        const specific = reason
          .split(',')
          .map((code) => placementReasons[code.trim()])
          .filter(Boolean);
        const description =
          reason === 'STALE_RECOMMENDATION'
            ? 'The selected location changed before confirmation.'
            : specific.join(' ') || 'The selected location is no longer suitable.';
        setConflict({
          title:
            terminal || reason === 'STALE_RECOMMENDATION' ? notice.title : 'Location unavailable',
          message: terminal ? notice.message : description,
          terminal,
          refreshed: false,
        });
        setSelection(null);
        if (!terminal) await requestRecommendations(result.batchId, true);
      } else {
        setError(describeApiError(cause, 'Unable to confirm placement.'));
      }
    }
  }

  return (
    <>
      <div className="eyebrow">OPERATIONS / RECEIVE</div>
      <h1>Receive batch</h1>
      <p className="lead">
        Register an incoming batch and find a suitable location. Recommendations come from the
        backend.
      </p>
      <div className="columns">
        <Card className="panel">
          <h2>1. Batch details</h2>
          <p className="hint">Fields marked * are required.</p>
          {error && (
            <Alert tone="error" title={error.title}>
              {error.message}
            </Alert>
          )}
          <form noValidate onSubmit={handleSubmit(submit)}>
            <fieldset
              disabled={placed || placementMutation.isPending || pending}
              style={{ border: 0, padding: 0, margin: 0, minWidth: 0 }}
            >
              <Select
                id="product"
                label="Product *"
                options={[
                  {
                    value: '',
                    label: products.isPending ? 'Loading products…' : 'Select a product',
                  },
                  ...(products.data ?? []).map((product) => ({
                    label: `${product.sku} — ${product.name}`,
                    value: String(product.id),
                  })),
                ]}
                disabled={products.isPending || products.isError}
                error={errors.productId?.message}
                required
                {...register('productId')}
              />
              {products.isError && <Alert tone="error">Unable to load active products.</Alert>}
              {products.isSuccess && !products.data.length && (
                <p>No active products are available.</p>
              )}
              <Input
                id="code"
                label="Batch code *"
                placeholder="e.g. BATCH-2026-001"
                error={errors.batchCode?.message}
                required
                {...register('batchCode')}
              />
              <Input
                id="quantity"
                label="Quantity *"
                type="number"
                min="1"
                max="9999"
                step="1"
                error={errors.quantity?.message}
                required
                {...register('quantity')}
              />
              <Input
                id="expiry"
                label="Expiry date (if applicable)"
                type="date"
                min={today}
                error={errors.expiry?.message}
                {...register('expiry')}
              />
              <div className="field">
                <label htmlFor="recommendation-strategy">Recommendation strategy</label>
                <select
                  id="recommendation-strategy"
                  value={strategy}
                  disabled={createdBatchId !== null}
                  onChange={(event) => setStrategy(event.target.value as RecommendationStrategy)}
                >
                  {Object.entries(strategyLabels).map(([code, label]) => (
                    <option key={code} value={code}>
                      {label}
                    </option>
                  ))}
                </select>
                <p className="hint">Choose a strategy before registering the batch.</p>
              </div>
              {strategy === 'weighted_score' && (
                <Input
                  id="recommendation-forecast"
                  label="Forecast horizon (days, optional)"
                  type="number"
                  min={1}
                  max={90}
                  step={1}
                  value={forecastHorizon}
                  disabled={createdBatchId !== null}
                  onChange={(event) => setForecastHorizon(event.target.value)}
                />
              )}
              <Button
                loading={pending}
                disabled={placementMutation.isPending || placed || createdBatchId !== null}
                type="submit"
              >
                Get recommendation
              </Button>
            </fieldset>
          </form>
          {createdBatchId !== null && !result && !recommendationMutation.isPending && (
            <div>
              <p className="hint">
                Batch #{createdBatchId} was registered. Recommendations could not be loaded.
              </p>
              <Button type="button" onClick={() => void requestRecommendations(createdBatchId)}>
                Retry recommendations for batch #{createdBatchId}
              </Button>
            </div>
          )}
        </Card>
        <Card className="panel">
          <h2>2. Ranked locations</h2>
          {conflict && (
            <>
              <Alert tone="warning" title={conflict.title}>
                {conflict.message}
                {conflict.refreshed &&
                  (result?.recommendations.length
                    ? ' Recommendations refreshed. Select a location to confirm.'
                    : ' Recommendations refreshed. No suitable locations remain.')}
              </Alert>
              {!conflict.terminal &&
                !conflict.refreshed &&
                !recommendationMutation.isPending &&
                createdBatchId !== null && (
                  <Button
                    type="button"
                    loading={recommendationMutation.isPending}
                    onClick={() => void requestRecommendations(createdBatchId, true)}
                  >
                    Refresh recommendations
                  </Button>
                )}
              {conflict.terminal && (
                <Button type="button" onClick={receiveAnotherBatch}>
                  Receive another batch
                </Button>
              )}
            </>
          )}
          {!result && pending ? (
            <Alert tone="info">Loading recommendations…</Alert>
          ) : !result ? (
            <div className="empty">
              <MapPinned size={36} />
              <h3>No recommendation yet</h3>
              <p>
                Enter batch details and request a recommendation to see feasible storage locations.
              </p>
            </div>
          ) : (
            <>
              <div className="success">
                Batch #{result.batchId} registered · {result.feasibleCount} feasible locations
              </div>
              <p className="hint">Strategy: {strategyLabels[result.strategy]}</p>
              {result.recommendations.length === 0 ? (
                <Alert tone="warning" title="No suitable storage locations">
                  No suitable location is available. Review the batch and location constraints.
                </Alert>
              ) : (
                <>
                  {!placed && (
                    <p className="hint">Select a feasible location and confirm placement.</p>
                  )}
                  {result.recommendations.map((item) => (
                    <RecommendationCard
                      key={item.locationId}
                      item={item}
                      strategy={result.strategy}
                      selected={selection === item.locationId}
                      disabled={
                        placementMutation.isPending || placed || blockedByConflict || pending
                      }
                      onSelect={() => {
                        if (selection !== item.locationId) setOverrideReason('');
                        setSelection(item.locationId);
                      }}
                    />
                  ))}
                  {needsReason && !placed && (
                    <div className="ui-field">
                      <label className="ui-label" htmlFor="placement-override-reason">
                        Reason for choosing a different location (required)
                      </label>
                      <textarea
                        className="ui-input"
                        id="placement-override-reason"
                        rows={3}
                        maxLength={500}
                        required
                        value={overrideReason}
                        disabled={placementMutation.isPending || blockedByConflict}
                        onChange={(event) => setOverrideReason(event.target.value)}
                      />
                    </div>
                  )}
                  <Button
                    type="button"
                    loading={placementMutation.isPending}
                    disabled={
                      !selected ||
                      (needsReason && !overrideReason.trim()) ||
                      pending ||
                      placed ||
                      blockedByConflict
                    }
                    onClick={() => void confirm()}
                  >
                    {placed ? 'Placement confirmed' : 'Confirm placement'}
                  </Button>
                </>
              )}
            </>
          )}
          {placed && placementMutation.data && (
            <PlacementSuccessCard
              placement={placementMutation.data}
              onReceiveAnotherBatch={receiveAnotherBatch}
            />
          )}
        </Card>
      </div>
    </>
  );
}
