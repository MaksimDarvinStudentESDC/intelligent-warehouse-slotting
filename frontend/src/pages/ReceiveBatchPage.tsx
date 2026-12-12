import { useRef, useState } from 'react';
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
import {
  createBatch,
  getActiveProducts,
  getWarehouseBatches,
  recommend,
  updateBatch,
} from '../services/batchService';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';
import { confirmPlacement } from '../services/placementService';
import type { Batch, RecommendationResult, RecommendationStrategy } from '../types/api';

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
  batchCode: z.string().trim().min(1, 'Batch code is required.').max(64),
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

const editSchema = schema.extend({
  quantity: z
    .string()
    .refine(
      (value) => /^\d+$/.test(value) && Number(value) >= 1 && Number(value) <= 2147483647,
      'Quantity must be a positive whole number up to 2147483647.',
    ),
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
  const [activeBatchId, setActiveBatchId] = useState<number | null>(null);
  const [resumedBatch, setResumedBatch] = useState<Batch | null>(null);
  const resumingBatch = resumedBatch !== null;
  const [editing, setEditing] = useState(false);
  const [editReceivingDate, setEditReceivingDate] = useState('');
  const [editError, setEditError] = useState<{ title: string; message: string } | null>(null);
  const [warehouseInput, setWarehouseInput] = useState('1');
  const warehouseId = Number(warehouseInput);
  const validWarehouse = Number.isSafeInteger(warehouseId) && warehouseId > 0;
  const rankedHeading = useRef<HTMLHeadingElement>(null);
  const batchListKey = ['warehouse-batches', warehouseId];
  const batches = useQuery({
    queryKey: batchListKey,
    queryFn: () => getWarehouseBatches(warehouseId),
    enabled: validWarehouse,
  });
  const products = useQuery({ queryKey: ['active-products'], queryFn: getActiveProducts });
  const productOptions = (products.data ?? []).filter(
    (product) =>
      !editing ||
      resumedBatch?.warehouseId === undefined ||
      product.warehouseId === resumedBatch.warehouseId,
  );
  const refreshBatches = () => {
    void queryClient.invalidateQueries({ queryKey: ['warehouse-batches'] });
  };
  const batchMutation = useMutation({ mutationFn: createBatch, onSuccess: refreshBatches });
  const editMutation = useMutation({ mutationFn: updateBatch, onSuccess: refreshBatches });
  const recommendationMutation = useMutation({ mutationFn: recommend });
  const placementMutation = useMutation({
    mutationFn: confirmPlacement,
    retry: false,
    onSuccess: (placement) => {
      queryClient.setQueriesData<Awaited<ReturnType<typeof getWarehouseBatches>>>(
        { queryKey: ['warehouse-batches'] },
        (previous) =>
          previous?.map((batch) =>
            batch.id === placement.batchId ? { ...batch, status: 'PLACED' } : batch,
          ),
      );
      refreshBatches();
      void queryClient.invalidateQueries({ queryKey: ['locations'] });
      void queryClient.invalidateQueries({ queryKey: ['movements'] });
    },
  });
  const awaiting = (batches.data ?? [])
    .filter((batch) => batch.status === 'AWAITING_PUTAWAY')
    .sort((a, b) => a.receivingDate.localeCompare(b.receivingDate) || a.id - b.id);
  const today = localToday();

  const {
    register,
    handleSubmit,
    reset,
    setFocus,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(editing ? editSchema : schema),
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

  function validateForecast() {
    if (
      forecastDays !== undefined &&
      (!Number.isInteger(forecastDays) || forecastDays < 1 || forecastDays > 90)
    ) {
      setError({
        title: 'Invalid forecast horizon',
        message: 'Enter a whole number between 1 and 90 days.',
      });
      return false;
    }
    return true;
  }

  async function continuePutaway(batch: Batch) {
    if (editing || pending || placementMutation.isPending || !validateForecast()) return;

    placementMutation.reset();
    setConflict(null);
    setError(null);
    setResult(null);
    setSelection(null);
    setOverrideReason('');
    setResumedBatch(batch);
    setActiveBatchId(batch.id);
    rankedHeading.current?.focus();
    await requestRecommendations(batch.id);
  }

  async function submit(values: FormValues) {
    if (
      pending ||
      activeBatchId !== null ||
      placementMutation.isPending ||
      placementMutation.isSuccess
    )
      return;
    if (!validateForecast()) return;
    placementMutation.reset();
    setConflict(null);
    setError(null);
    setResult(null);
    setSelection(null);
    // Never reuse a previously created batch for a newly submitted form.
    setActiveBatchId(null);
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
      setActiveBatchId(batch.id);
      await requestRecommendations(batch.id);
    } catch (cause) {
      setError(describeApiError(cause, 'Unable to register the batch.'));
    }
  }

  function editBatch(batch: Batch) {
    setEditError(null);
    setEditReceivingDate(batch.receivingDate);
    reset({
      productId: batch.productId === undefined ? '' : String(batch.productId),
      batchCode: batch.batchCode,
      quantity: String(batch.quantity),
      expiry: batch.expiryDate ?? '',
    });
    setEditing(true);
    requestAnimationFrame(() => setFocus('batchCode'));
  }

  async function saveBatch(values: FormValues) {
    if (!resumedBatch || pending || placementMutation.isPending) return;
    if (!editReceivingDate || (values.expiry && values.expiry <= editReceivingDate)) {
      setEditError({
        title: 'Check the batch dates',
        message: 'Enter a receiving date. If specified, expiry must be after receiving.',
      });
      return;
    }

    setEditError(null);
    try {
      const updated = await editMutation.mutateAsync({
        batchId: resumedBatch.id,
        data: {
          productId: Number(values.productId),
          batchCode: values.batchCode,
          quantity: Number(values.quantity),
          receivingDate: editReceivingDate,
          expiryDate: values.expiry || null,
        },
      });
      setResumedBatch(updated);
      setResult(null);
      setSelection(null);
      setOverrideReason('');
      setConflict(null);
      setError(null);
      setEditing(false);
      await requestRecommendations(updated.id, true);
    } catch (cause) {
      if (
        cause instanceof ApiError &&
        apiErrorReason(cause.message) === 'BATCH_NOT_AWAITING_PUTAWAY'
      ) {
        refreshBatches();
        setEditing(false);
        setResult(null);
        setSelection(null);
        setConflict({
          ...describeApiError(cause, 'Unable to save batch changes.'),
          terminal: true,
          refreshed: false,
        });
        return;
      }
      setEditError(
        cause instanceof ApiError && cause.status === 400
          ? { title: 'Check the batch details', message: cause.message }
          : describeApiError(cause, 'Unable to save batch changes.'),
      );
    }
  }

  const pending =
    batchMutation.isPending || editMutation.isPending || recommendationMutation.isPending;
  const blockedByConflict = conflict !== null && !conflict.refreshed;
  const selected = result?.recommendations.find((item) => item.locationId === selection);
  const recommendedLocationId = result?.recommendations[0]?.locationId;
  const isAlternative = selected !== undefined && selected.locationId !== recommendedLocationId;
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
    setActiveBatchId(null);
    setResumedBatch(null);
    setEditing(false);
    setEditError(null);
    setStrategy('weighted_score');
    setForecastHorizon('');
    reset();
    // Focus after the disabled fieldset has been enabled again.
    requestAnimationFrame(() => setFocus('productId'));
  }

  async function confirm() {
    if (
      editing ||
      !result ||
      !selected ||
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
        ...(isAlternative && overrideReason.trim()
          ? { overrideReason: overrideReason.trim() }
          : {}),
      });
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 409) {
        const reason = apiErrorReason(cause.message);
        const terminal = [
          'BATCH_NOT_AWAITING_PUTAWAY',
          'BATCH_EXPIRED',
          'WAREHOUSE_MISMATCH',
        ].includes(reason);
        if (reason === 'BATCH_NOT_AWAITING_PUTAWAY') refreshBatches();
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
          {resumedBatch && !editing && (
            <dl>
              <dt>Product</dt>
              <dd>
                {[resumedBatch.productSku, resumedBatch.productName].filter(Boolean).join(' — ') ||
                  'Product details unavailable'}
              </dd>
              <dt>Batch code</dt>
              <dd>{resumedBatch.batchCode}</dd>
              <dt>Quantity</dt>
              <dd>{resumedBatch.quantity}</dd>
              <dt>Receiving date</dt>
              <dd>{resumedBatch.receivingDate}</dd>
              <dt>Expiry date</dt>
              <dd>{resumedBatch.expiryDate ?? '—'}</dd>
            </dl>
          )}
          {resumedBatch && !editing && !placed && !conflict?.terminal && (
            <Button
              type="button"
              variant="secondary"
              disabled={pending || placementMutation.isPending}
              onClick={() => editBatch(resumedBatch)}
            >
              Edit batch
            </Button>
          )}
          {editing && editError && (
            <Alert tone="error" title={editError.title}>
              {editError.message}
            </Alert>
          )}
          {!resumingBatch && <p className="hint">Fields marked * are required.</p>}
          {error && !resumingBatch && (
            <Alert tone="error" title={error.title}>
              {error.message}
            </Alert>
          )}
          <form noValidate onSubmit={handleSubmit(editing ? saveBatch : submit)}>
            <fieldset
              hidden={resumingBatch && !editing}
              disabled={
                (resumingBatch && !editing) || placed || placementMutation.isPending || pending
              }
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
                  ...(editing &&
                  resumedBatch?.productId !== undefined &&
                  !productOptions.some((product) => product.id === resumedBatch.productId)
                    ? [
                        {
                          value: String(resumedBatch.productId),
                          label:
                            [resumedBatch.productSku, resumedBatch.productName]
                              .filter(Boolean)
                              .join(' — ') || `Product #${resumedBatch.productId}`,
                        },
                      ]
                    : []),
                  ...productOptions.map((product) => ({
                    label: `${product.sku} — ${product.name}`,
                    value: String(product.id),
                  })),
                ]}
                disabled={!editing && (products.isPending || products.isError)}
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
                max={editing ? 2147483647 : 9999}
                step="1"
                error={errors.quantity?.message}
                required
                {...register('quantity')}
              />
              {editing && (
                <Input
                  id="edit-receiving-date"
                  label="Receiving date *"
                  type="date"
                  required
                  value={editReceivingDate}
                  onChange={(event) => setEditReceivingDate(event.target.value)}
                />
              )}
              <Input
                id="expiry"
                label="Expiry date (if applicable)"
                type="date"
                min={editing ? undefined : today}
                error={errors.expiry?.message}
                {...register('expiry')}
              />
              {editing ? (
                <div className="action-group">
                  <Button type="submit" loading={editMutation.isPending}>
                    Save changes
                  </Button>
                  <Button type="button" variant="secondary" onClick={() => setEditing(false)}>
                    Cancel edit
                  </Button>
                </div>
              ) : (
                <>
                  <div className="field">
                    <label htmlFor="recommendation-strategy">Recommendation strategy</label>
                    <select
                      id="recommendation-strategy"
                      value={strategy}
                      disabled={activeBatchId !== null}
                      onChange={(event) =>
                        setStrategy(event.target.value as RecommendationStrategy)
                      }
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
                      disabled={activeBatchId !== null}
                      onChange={(event) => setForecastHorizon(event.target.value)}
                    />
                  )}
                  <Button
                    loading={pending}
                    disabled={placementMutation.isPending || placed || activeBatchId !== null}
                    type="submit"
                  >
                    Get recommendation
                  </Button>
                </>
              )}
            </fieldset>
          </form>
          {!resumingBatch &&
            activeBatchId !== null &&
            !result &&
            !recommendationMutation.isPending && (
              <div>
                <p className="hint">
                  Batch #{activeBatchId} was registered. Recommendations could not be loaded.
                </p>
                <Button type="button" onClick={() => void requestRecommendations(activeBatchId)}>
                  Retry recommendations for batch #{activeBatchId}
                </Button>
              </div>
            )}
        </Card>
        <Card className="panel">
          <h2 ref={rankedHeading} tabIndex={-1}>
            2. Ranked locations
          </h2>
          {resumingBatch && error && (
            <Alert tone="error" title={error.title}>
              {error.message}
            </Alert>
          )}
          {resumingBatch && activeBatchId !== null && error && !result && !pending && !editing && (
            <Button type="button" onClick={() => void requestRecommendations(activeBatchId)}>
              Retry recommendations for batch #{activeBatchId}
            </Button>
          )}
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
                !editing &&
                !recommendationMutation.isPending &&
                activeBatchId !== null && (
                  <Button
                    type="button"
                    loading={recommendationMutation.isPending}
                    onClick={() => void requestRecommendations(activeBatchId, true)}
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
          {editing ? (
            <p className="hint">Save or cancel your changes to continue with placement.</p>
          ) : !result && pending ? (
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
                Batch #{result.batchId}
                {resumingBatch ? '' : ' registered'} · {result.feasibleCount} feasible locations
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
                        editing ||
                        placementMutation.isPending ||
                        placed ||
                        blockedByConflict ||
                        pending
                      }
                      onSelect={() => {
                        if (selection !== item.locationId) setOverrideReason('');
                        setSelection(item.locationId);
                      }}
                    />
                  ))}
                  {isAlternative && !placed && (
                    <div className="ui-field">
                      <label className="ui-label" htmlFor="placement-override-reason">
                        Reason for choosing a different location (optional)
                      </label>
                      <textarea
                        className="ui-input"
                        id="placement-override-reason"
                        rows={3}
                        maxLength={500}
                        value={overrideReason}
                        disabled={editing || placementMutation.isPending || blockedByConflict}
                        onChange={(event) => setOverrideReason(event.target.value)}
                      />
                    </div>
                  )}
                </>
              )}
            </>
          )}
          {!editing &&
            (Boolean(result?.recommendations.length) ||
              (resumingBatch && !placed && !conflict?.terminal)) && (
              <div className="action-group">
                {Boolean(result?.recommendations.length) && (
                  <Button
                    type="button"
                    loading={placementMutation.isPending}
                    disabled={editing || !selected || pending || placed || blockedByConflict}
                    onClick={() => void confirm()}
                  >
                    {placed ? 'Placement confirmed' : 'Confirm placement'}
                  </Button>
                )}
                {resumingBatch && !placed && !conflict?.terminal && (
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={editing || pending || placementMutation.isPending}
                    onClick={receiveAnotherBatch}
                  >
                    Back to receiving
                  </Button>
                )}
              </div>
            )}
          {placed && placementMutation.data && (
            <PlacementSuccessCard
              placement={placementMutation.data}
              onReceiveAnotherBatch={receiveAnotherBatch}
            />
          )}
        </Card>
      </div>
      <Card className="panel section-spacing">
        <h2>Awaiting putaway</h2>
        <Input
          id="putaway-warehouse"
          label="Warehouse ID"
          type="number"
          min={1}
          step={1}
          value={warehouseInput}
          onChange={(event) => setWarehouseInput(event.target.value)}
          error={validWarehouse ? undefined : 'Enter a positive warehouse ID.'}
        />
        {validWarehouse && (
          <>
            {batches.isPending ? (
              <p role="status">Loading batches…</p>
            ) : batches.isError ? (
              <>
                <Alert tone="error">Unable to load batches awaiting putaway.</Alert>
                <Button
                  type="button"
                  loading={batches.isFetching}
                  onClick={() => void batches.refetch()}
                >
                  Retry loading batches
                </Button>
              </>
            ) : awaiting.length === 0 ? (
              <p>No batches awaiting putaway.</p>
            ) : (
              <div
                className="tablewrap"
                role="region"
                aria-label="Batches awaiting putaway"
                tabIndex={0}
              >
                <table>
                  <thead>
                    <tr>
                      <th scope="col">Batch code</th>
                      <th scope="col">Quantity</th>
                      <th scope="col">Receiving date</th>
                      <th scope="col">Expiry date</th>
                      <th scope="col">Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {awaiting.map((batch) => (
                      <tr key={batch.id}>
                        <th scope="row">{batch.batchCode}</th>
                        <td>{batch.quantity}</td>
                        <td>{batch.receivingDate}</td>
                        <td>{batch.expiryDate ?? '—'}</td>
                        <td>
                          <Button
                            type="button"
                            aria-label={`Continue putaway for ${batch.batchCode}`}
                            disabled={editing || pending || placementMutation.isPending}
                            onClick={() => void continuePutaway(batch)}
                          >
                            Continue putaway
                          </Button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </>
        )}
      </Card>
    </>
  );
}
