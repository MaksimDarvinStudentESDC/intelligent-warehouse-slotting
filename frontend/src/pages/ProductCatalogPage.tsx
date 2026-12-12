import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Alert from '../components/ui/Alert';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';
import {
  archiveCatalogProduct,
  getProductCatalog,
  updateCatalogProduct,
  type CatalogProduct,
  type ProductDetailsInput,
} from '../services/productCatalogService';

const catalogKey = ['product-catalog'];

function ProductForm({
  product,
  saving,
  onSave,
  onCancel,
}: {
  product: CatalogProduct;
  saving: boolean;
  onSave: (details: ProductDetailsInput) => void;
  onCancel: () => void;
}) {
  const [validation, setValidation] = useState('');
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
    const compatibilityGroupId = optionalNumber('compatibilityGroupId');
    if (compatibilityGroupId !== null && !Number.isSafeInteger(compatibilityGroupId)) {
      setValidation('Enter a valid compatibility group ID.');
      return;
    }
    setValidation('');
    onSave({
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
      <h2>Edit product</h2>
      {validation && <Alert tone="error">{validation}</Alert>}
      <fieldset disabled={saving} className="catalog-fieldset" aria-label="Product details">
        <Input label="SKU" name="sku" defaultValue={product.sku} required maxLength={64} />
        <Input
          label="Product name"
          name="name"
          defaultValue={product.name}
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
            defaultValue={product[field]}
            type="number"
            min={1}
            max={2147483647}
            step={1}
            required
          />
        ))}
        <Input
          label="Unit weight (kg)"
          name="unitWeightKg"
          defaultValue={product.unitWeightKg}
          type="number"
          min={0.001}
          max={9999999.999}
          step={0.001}
          required
        />
        <Input
          label="Compatibility group ID"
          name="compatibilityGroupId"
          defaultValue={product.compatibilityGroupId ?? ''}
          type="number"
          min={1}
          step={1}
        />
        <Input
          label="Shelf life (days)"
          name="shelfLifeDays"
          defaultValue={product.shelfLifeDays ?? ''}
          type="number"
          min={1}
          max={2147483647}
          step={1}
        />
        <Select
          label="Outbound flow"
          name="outboundFlow"
          defaultValue={product.outboundFlow}
          options={[
            { value: 'PICKING', label: 'Picking' },
            { value: 'SHIPPING', label: 'Shipping' },
          ]}
        />
        <Button type="submit" loading={saving}>
          Save changes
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
  const [action, setAction] = useState<{
    type: 'edit' | 'archive';
    product: CatalogProduct;
  } | null>(null);
  const actionPanel = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (action) actionPanel.current?.focus();
  }, [action]);
  const [notice, setNotice] = useState('');
  const mutation = useMutation({
    mutationFn: (command: { id: number; details?: ProductDetailsInput }) =>
      command.details
        ? updateCatalogProduct(command.id, command.details)
        : archiveCatalogProduct(command.id),
    onSuccess: (product) => {
      queryClient.setQueryData<CatalogProduct[]>(catalogKey, (previous) =>
        previous?.flatMap((item) =>
          item.id !== product.id ? [item] : product.archived ? [] : [product],
        ),
      );
      void queryClient.invalidateQueries({ queryKey: catalogKey });
      void queryClient.invalidateQueries({ queryKey: ['active-products'] });
      setNotice(product.archived ? `${product.sku} archived.` : `${product.sku} saved.`);
      setAction(null);
    },
  });
  const search = query.trim().toLowerCase();
  const products = catalog.data?.filter(
    (product) =>
      product.sku.toLowerCase().includes(search) || product.name.toLowerCase().includes(search),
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
      <h1>Products</h1>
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
            {action.type === 'edit' ? (
              <ProductForm
                key={action.product.id}
                product={action.product}
                saving={mutation.isPending}
                onCancel={cancel}
                onSave={(details) => mutation.mutate({ id: action.product.id, details })}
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
                    <th scope="col">SKU</th>
                    <th scope="col">Product</th>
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
