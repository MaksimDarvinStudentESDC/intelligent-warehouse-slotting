import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { MapPinned } from 'lucide-react';
import Button from '../components/ui/Button';
import Input from '../components/ui/Input';
import Card from '../components/ui/Card';
import Alert from '../components/ui/Alert';
import RecommendationCard from '../components/RecommendationCard';
import PlacementSuccessCard from '../components/PlacementSuccessCard';
import { createBatch, recommend } from '../services/batchService';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';
import { confirmPlacement } from '../services/placementService';
import type { RecommendationResult, RecommendationStrategy } from '../types/api';

const strategyLabels: Record<RecommendationStrategy, string> = {
  weighted_score: 'Optimized — Weighted Score',
  nearest_feasible: 'B1 — Nearest Feasible',
  pick_frequency: 'B2 — Pick Frequency',
};

const schema = z.object({
  productId: z
    .string()
    .trim()
    .min(1, 'Product ID is required.')
    .refine(
      (value) => /^\d+$/.test(value) && Number.isSafeInteger(Number(value)) && Number(value) > 0,
      'Product ID must be a positive whole number.',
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
  } | null>(null);
  const [strategy, setStrategy] = useState<RecommendationStrategy>('weighted_score');
  const [error, setError] = useState<{ title: string; message: string } | null>(null);
  const [result, setResult] = useState<RecommendationResult | null>(null);
  const [selection, setSelection] = useState<number | null>(null);
  const [createdBatchId, setCreatedBatchId] = useState<number | null>(null);
  const batchMutation = useMutation({ mutationFn: createBatch });
  const recommendationMutation = useMutation({ mutationFn: recommend });
  const placementMutation = useMutation({
    mutationFn: confirmPlacement,
    retry: false,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['locations'] });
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

  async function requestRecommendations(batchId: number, refresh = false) {
    try {
      const recommendations = await recommendationMutation.mutateAsync({ batchId, strategy });
      setResult(recommendations);
      setSelection(refresh ? null : (recommendations.recommendations[0]?.locationId ?? null));
      setConflict(null);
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
  const selected = result?.recommendations.find((item) => item.locationId === selection);
  const placed = placementMutation.isSuccess;

  function receiveAnotherBatch() {
    placementMutation.reset();
    batchMutation.reset();
    recommendationMutation.reset();
    setConflict(null);
    setError(null);
    setResult(null);
    setSelection(null);
    setCreatedBatchId(null);
    setStrategy('weighted_score');
    reset();
    // Focus after the disabled fieldset has been enabled again.
    requestAnimationFrame(() => setFocus('productId'));
  }

  async function confirm() {
    if (!result || !selected || pending || placementMutation.isPending || placed || conflict)
      return;
    setError(null);
    try {
      await placementMutation.mutateAsync({
        batchId: result.batchId,
        locationId: selected.locationId,
        locationVersion: selected.locationVersion,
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
        setConflict({
          ...notice,
          terminal,
          message:
            terminal || reason === 'STALE_RECOMMENDATION'
              ? notice.message
              : 'The selected location is no longer suitable. Refresh recommendations before continuing.',
        });
        setSelection(null);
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
              <Input
                id="product"
                label="Product ID *"
                type="number"
                min="1"
                step="1"
                placeholder="Existing product ID"
                hint="Temporary ID input until GET /api/products is implemented."
                error={errors.productId?.message}
                required
                {...register('productId')}
              />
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
              </Alert>
              {!conflict.terminal && createdBatchId !== null && (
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
                      disabled={placementMutation.isPending || placed || !!conflict || pending}
                      onSelect={() => setSelection(item.locationId)}
                    />
                  ))}
                  <Button
                    type="button"
                    loading={placementMutation.isPending}
                    disabled={!selected || pending || placed || !!conflict}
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
