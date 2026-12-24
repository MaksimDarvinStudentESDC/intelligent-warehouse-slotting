import SortableHeader from '../components/ui/SortableHeader';
import { sortRows, useTableSort } from '../utils/tableSort';
import './ProductCatalogPage.css';
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Alert from '../components/ui/Alert';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import CompatibilityGroupSearch, {
  type GroupSelection,
} from '../components/CompatibilityGroupSearch';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';
import {
  archiveCatalogProduct,
  createCatalogProduct,
  getProductCatalog,
  getCompatibilityGroups,
  updateCatalogProduct,
  type CatalogProduct,
  type ProductDetailsInput,
} from '../services/productCatalogService';

const catalogKey = ['product-catalog'];

function ProductForm({
  product,
  defaultWarehouseId,
  saving,
  onSave,
  onCancel,
}: {
  product?: CatalogProduct;
  defaultWarehouseId?: number;
  saving: boolean;
  onSave: (warehouseId: number, details: ProductDetailsInput) => void;
  onCancel: () => void;
}) {
  const [validation, setValidation] = useState('');
  const [warehouseInput, setWarehouseInput] = useState(
    String(product?.warehouseId ?? defaultWarehouseId ?? ''),
  );
  const warehouseId = Number(warehouseInput);
  const validWarehouse = Number.isSafeInteger(warehouseId) && warehouseId > 0;
  const [groupSelection, setGroupSelection] = useState<GroupSelection>({
    id: product?.compatibilityGroupId ?? null,
    search: null,
  });
  const groups = useQuery({
    queryKey: ['compatibility-groups', warehouseId],
    queryFn: () => getCompatibilityGroups(warehouseId),
    enabled: validWarehouse,
    retry: false,
  });
  const groupsReady = validWarehouse && groups.isSuccess && !groups.isFetching;
  const missingGroup =
    groupsReady &&
    groupSelection.id !== null &&
    !groups.data?.some((group) => group.id === groupSelection.id);
  const [dimensions, setDimensions] = useState({
    lengthMm: product?.lengthMm ?? 0,
    widthMm: product?.widthMm ?? 0,
    heightMm: product?.heightMm ?? 0,
  });
  const volume = (dimensions.lengthMm * dimensions.widthMm * dimensions.heightMm) / 1_000_000;
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    const values = new FormData(event.currentTarget);
    const text = (name: keyof ProductDetailsInput) => String(values.get(name) ?? '').trim();
    const optionalNumber = (name: keyof ProductDetailsInput) =>
      text(name) === '' ? null : Number(text(name));
    const sku = text('sku');
    const name = text('name');
    if (!sku || !name) {
      setValidation('Enter a SKU and product name.');
      return;
    }
    const lengthMm = Number(text('lengthMm'));
    const widthMm = Number(text('widthMm'));
    const heightMm = Number(text('heightMm'));
    if ((lengthMm * widthMm * heightMm) / 1_000_000 >= 100_000_000) {
      setValidation('The dimensions exceed the supported product volume.');
      return;
    }
    if (!validWarehouse) {
      setValidation('Enter a valid warehouse ID.');
      return;
    }
    if (!groupsReady) {
      setValidation('Load compatibility groups before saving the product.');
      return;
    }
    if (groupSelection.search !== null || missingGroup) {
      setValidation('Select a matching compatibility group or clear the field.');
      return;
    }
    const compatibilityGroupId = groupSelection.id;
    setValidation('');
    onSave(warehouseId, {
      sku,
      name,
      lengthMm,
      widthMm,
      heightMm,
      unitWeightKg: Number(text('unitWeightKg')),
      compatibilityGroupId,
      shelfLifeDays: optionalNumber('shelfLifeDays'),
      outboundFlow: text('outboundFlow') === 'SHIPPING' ? 'SHIPPING' : 'PICKING',
    });
  }

  return (
    <form onSubmit={submit}>
      <h2>{product ? 'Edit product' : 'Add product'}</h2>
      {validation && <Alert tone="error">{validation}</Alert>}
      <fieldset disabled={saving} className="catalog-fieldset" aria-label="Product details">
        {!product && (
          <Input
            label="Warehouse ID"
            name="warehouseId"
            type="number"
            min={1}
            step={1}
            required
            value={warehouseInput}
            onChange={(event) => {
              setWarehouseInput(event.target.value);
              setGroupSelection({ id: null, search: null });
              setValidation('');
            }}
          />
        )}
        <Input label="SKU" name="sku" defaultValue={product?.sku} required maxLength={64} />
        <Input
          label="Product name"
          name="name"
          defaultValue={product?.name}
          required
          maxLength={255}
        />
        {(
          [
            ['lengthMm', 'Length (mm)'],
            ['widthMm', 'Width (mm)'],
            ['heightMm', 'Height (mm)'],
          ] as const
        ).map(([field, label]) => (
          <Input
            key={field}
            label={label}
            name={field}
            defaultValue={product?.[field]}
            onChange={(event) => {
              const value = Number(event.target.value);
              setDimensions((current) => ({ ...current, [field]: value }));
            }}
            type="number"
            min={1}
            max={2147483647}
            step={1}
            required
          />
        ))}
        <div className="ui-hint" aria-live="polite">
          Unit volume (dm³): {volume > 0 && volume < 100_000_000 ? Number(volume.toFixed(6)) : '—'}
        </div>
        <Input
          label="Unit weight (kg)"
          name="unitWeightKg"
          defaultValue={product?.unitWeightKg}
          type="number"
          min={0.001}
          max={9999999.999}
          step={0.001}
          required
        />
        <CompatibilityGroupSearch
          key={warehouseInput}
          groups={groups.data ?? []}
          selection={groupSelection}
          onChange={(selection) => {
            setGroupSelection(selection);
            setValidation('');
          }}
          disabled={!groupsReady || saving}
        />
        {!validWarehouse && (
          <p className="ui-hint">Enter a warehouse ID to load its compatibility groups.</p>
        )}
        {validWarehouse && groups.isFetching && <p role="status">Loading compatibility groups…</p>}
        {validWarehouse && groups.isError && (
          <>
            <Alert tone="error">Unable to load compatibility groups.</Alert>
            <Button type="button" variant="secondary" onClick={() => void groups.refetch()}>
              Retry loading groups
            </Button>
          </>
        )}
        {missingGroup && (
          <Alert tone="error">
            The saved compatibility group is unavailable. Select another group or clear it.
          </Alert>
        )}
        <Input
          label="Shelf life (days)"
          name="shelfLifeDays"
          defaultValue={product?.shelfLifeDays ?? ''}
          type="number"
          min={1}
          max={2147483647}
          step={1}
        />
        <Select
          label="Outbound flow"
          name="outboundFlow"
          defaultValue={product?.outboundFlow ?? 'PICKING'}
          options={[
            { value: 'PICKING', label: 'Picking' },
            { value: 'SHIPPING', label: 'Shipping' },
          ]}
        />
        <Button type="submit" loading={saving} disabled={!groupsReady}>
          {product ? 'Save changes' : 'Create product'}
        </Button>{' '}
        <Button type="button" variant="secondary" onClick={onCancel}>
          Cancel
        </Button>
      </fieldset>
    </form>
  );
}

export default function ProductCatalogPage() {
  const queryClient = useQueryClient();
  const catalog = useQuery({ queryKey: catalogKey, queryFn: getProductCatalog });
  const [query, setQuery] = useState('');
  const { sort, changeSort } = useTableSort<'sku' | 'name'>('sku');
  const [action, setAction] = useState<
    { type: 'create' } | { type: 'edit' | 'archive'; product: CatalogProduct } | null
  >(null);
  const actionPanel = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (action) actionPanel.current?.focus();
  }, [action]);
  const [notice, setNotice] = useState('');
  const mutation = useMutation({
    mutationFn: (
      command:
        | { warehouseId: number; details: ProductDetailsInput }
        | { id: number; details?: ProductDetailsInput },
    ) => {
      if ('warehouseId' in command)
        return createCatalogProduct(command.warehouseId, command.details);
      return command.details
        ? updateCatalogProduct(command.id, command.details)
        : archiveCatalogProduct(command.id);
    },
    onSuccess: (product, command) => {
      const created = 'warehouseId' in command;
      if (created) setQuery('');
      queryClient.setQueryData<CatalogProduct[]>(catalogKey, (previous) => {
        if (created) return [product, ...(previous ?? []).filter((item) => item.id !== product.id)];
        return previous?.flatMap((item) =>
          item.id !== product.id ? [item] : product.archived ? [] : [product],
        );
      });
      void queryClient.invalidateQueries({ queryKey: catalogKey });
      void queryClient.invalidateQueries({ queryKey: ['active-products'] });
      setNotice(
        created
          ? `${product.sku} created.`
          : product.archived
            ? `${product.sku} archived.`
            : `${product.sku} saved.`,
      );
      setAction(null);
    },
  });
  const search = query.trim().toLowerCase();
  const products = sortRows(
    (catalog.data ?? []).filter(
      (product) =>
        product.sku.toLowerCase().includes(search) || product.name.toLowerCase().includes(search),
    ),
    sort,
    (product, key) => product[key],
    (a, b) => a.id - b.id,
  );
  function open(type: 'edit' | 'archive', product: CatalogProduct) {
    mutation.reset();
    setNotice('');
    setAction({ type, product });
  }
  function cancel() {
    mutation.reset();
    setAction(null);
  }
  const problem = describeApiError(mutation.error, 'Unable to save product changes.');
  const reason = mutation.error instanceof ApiError ? apiErrorReason(mutation.error.message) : '';

  return (
    <>
      <div className="catalog-heading">
        <h1>Products</h1>
        <Button
          type="button"
          disabled={action !== null}
          onClick={() => {
            mutation.reset();
            setNotice('');
            setAction({ type: 'create' });
          }}
        >
          Add product
        </Button>
      </div>
      {notice && <Alert tone="success">{notice}</Alert>}
      {action && (
        <div ref={actionPanel} tabIndex={-1} aria-label="Product action" role="region">
          <Card className="panel">
            {mutation.isError && (
              <Alert tone="error" title={problem.title}>
                {reason &&
                mutation.error instanceof ApiError &&
                [400, 404, 409].includes(mutation.error.status)
                  ? reason
                  : problem.message}
              </Alert>
            )}
            {action.type !== 'archive' ? (
              <ProductForm
                key={action.type === 'create' ? 'create' : action.product.id}
                product={action.type === 'create' ? undefined : action.product}
                defaultWarehouseId={catalog.data?.[0]?.warehouseId}
                saving={mutation.isPending}
                onCancel={cancel}
                onSave={(warehouseId, details) =>
                  mutation.mutate(
                    action.type === 'create'
                      ? { warehouseId, details }
                      : { id: action.product.id, details },
                  )
                }
              />
            ) : (
              <section aria-labelledby="archive-product-heading">
                <h2 id="archive-product-heading">Archive {action.product.sku}?</h2>
                <p>
                  This product will disappear from the receiving list. Existing batches will be
                  retained.
                </p>
                <Button
                  type="button"
                  loading={mutation.isPending}
                  onClick={() => mutation.mutate({ id: action.product.id })}
                >
                  Confirm archive
                </Button>{' '}
                <Button
                  type="button"
                  variant="secondary"
                  disabled={mutation.isPending}
                  onClick={cancel}
                >
                  Cancel
                </Button>
              </section>
            )}
          </Card>
        </div>
      )}
      <Card className="panel">
        <Input
          id="catalog-search"
          label="Search products"
          type="search"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
        {catalog.isPending && <p role="status">Loading products…</p>}
        {catalog.isError && (
          <>
            <Alert tone="error">Unable to load the product catalog.</Alert>
            <Button
              type="button"
              loading={catalog.isFetching}
              onClick={() => void catalog.refetch()}
            >
              Retry
            </Button>
          </>
        )}
        {catalog.isSuccess &&
          (!products?.length ? (
            <p>{search ? 'No matching products.' : 'No active products.'}</p>
          ) : (
            <div className="tablewrap" role="region" aria-label="Active products" tabIndex={0}>
              <table>
                <thead>
                  <tr>
                    <SortableHeader column="sku" label="SKU" sort={sort} onSort={changeSort} />
                    <SortableHeader column="name" label="Product" sort={sort} onSort={changeSort} />
                    <th scope="col">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {products.map((product) => (
                    <tr key={product.id}>
                      <th scope="row">{product.sku}</th>
                      <td>{product.name}</td>
                      <td>
                        <Button
                          type="button"
                          variant="secondary"
                          disabled={action !== null}
                          aria-label={`Edit ${product.sku}`}
                          onClick={() => open('edit', product)}
                        >
                          Edit
                        </Button>{' '}
                        <Button
                          type="button"
                          variant="secondary"
                          disabled={action !== null}
                          aria-label={`Archive ${product.sku}`}
                          onClick={() => open('archive', product)}
                        >
                          Archive
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ))}
      </Card>
    </>
  );
}
