import SortableHeader from '../components/ui/SortableHeader';
import { sortRows, useTableSort } from '../utils/tableSort';
import { useState, type FormEvent } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { ApiError, api } from '../services/apiClient';
import Alert from '../components/ui/Alert';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';

type Job = {
  id: number;
  fileName: string;
  status: 'pending' | 'running' | 'completed' | 'failed';
  total: number;
  imported: number;
  skipped: number;
  failed: number;
  errors: { line: number; reason: string }[];
  failureReason: string | null;
};

const formats = {
  products: {
    label: 'Products',
    csv: 'sku,name,length_mm,width_mm,height_mm,unit_weight_kg,outbound_flow,compat_group_code,shelf_life_days\nDEMO-001,Demo product,100,100,100,0.250,picking,,\n',
  },
  zones: {
    label: 'Zones',
    csv: 'code,name,zone_type,tier_to_picking,tier_to_shipping\nCSV-STORAGE,CSV Storage,storage,fast,middle\n',
  },
  locations: {
    label: 'Locations',
    csv: 'code,zone_code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m\nCSV-A01,CSV-STORAGE,1000,250,1000,1000,1000,10,5,8\n',
  },
  compat_groups: {
    label: 'Compatibility groups',
    csv: 'code,name\nCSV-FOOD,Food\nCSV-CLEANING,Cleaning supplies\n',
  },
  compat_conflicts: {
    label: 'Compatibility conflicts',
    csv: 'group_a_code,group_b_code\nCSV-FOOD,CSV-CLEANING\n',
  },
  batches: {
    label: 'Batches',
    csv: 'batch_code,sku,quantity,receiving_date,expiry_date\nCSV-BATCH-001,CSV-CHECK-001,2,2026-12-05,\n',
  },
  outbound_history: {
    label: 'Outbound history',
    csv: 'sku,event_date,quantity,picks_count\nCSV-CHECK-001,2026-12-03,12,3\nCSV-CHECK-001,2026-12-04,8,2\n',
  },
} as const;

type ImportType = keyof typeof formats;

export default function ProductImportPage() {
  const [warehouseId, setWarehouseId] = useState('1');
  const [type, setType] = useState<ImportType>('products');
  const format = formats[type];
  const [file, setFile] = useState<File | null>(null);
  const [jobId, setJobId] = useState<number | null>(null);
  const { sort, changeSort } = useTableSort<'line' | 'reason'>('line');
  const submit = useMutation({
    mutationFn: ({
      selectedFile,
      selectedType,
    }: {
      selectedFile: File;
      selectedType: ImportType;
    }) => {
      const body = new FormData();
      body.append('warehouseId', warehouseId);
      body.append('file', selectedFile);
      return api<{ id: number }>(`/imports/${selectedType}`, { method: 'POST', body });
    },
    onSuccess: ({ id }) => setJobId(id),
  });
  const result = useQuery({
    queryKey: ['csv-import', type, jobId],
    queryFn: () => api<Job>(`/imports/${type}/${jobId}`),
    enabled: jobId !== null,
    refetchInterval: ({ state }) =>
      state.data?.status === 'completed' || state.data?.status === 'failed' ? false : 1000,
  });
  const job = result.data;
  const errors = sortRows(
    job?.errors ?? [],
    sort,
    (error, key) => error[key],
    (a, b) => a.line - b.line,
  );
  const processed = job ? job.imported + job.skipped + job.failed : 0;
  const busy =
    submit.isPending ||
    (jobId !== null && !result.isError && !job) ||
    job?.status === 'pending' ||
    job?.status === 'running';

  function start(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || !file) return;
    setJobId(null);
    submit.mutate({ selectedFile: file, selectedType: type });
  }

  return (
    <>
      <h1>Data import</h1>
      <Card className="panel">
        <p>Upload a UTF-8 CSV using the selected template.</p>
        <p>
          <a
            href={`data:text/csv;charset=utf-8,${encodeURIComponent(format.csv)}`}
            download={`${type}.csv`}
          >
            Download {type}.csv
          </a>
        </p>
        {type === 'locations' && <p>Import the storage zones before uploading locations.</p>}
        {type === 'compat_conflicts' && (
          <p>Import both compatibility groups before uploading conflicts.</p>
        )}
        {type === 'batches' && <p>Use an existing product SKU from the selected warehouse.</p>}
        {type === 'outbound_history' && <p>Use one row per product SKU and date.</p>}
        <form onSubmit={start}>
          <Select
            id="import-type"
            label="Data type"
            value={type}
            disabled={busy}
            options={Object.entries(formats).map(([value, item]) => ({ value, label: item.label }))}
            onChange={(event) => {
              setType(event.target.value as ImportType);
              setJobId(null);
              setFile(null);
              submit.reset();
            }}
          />
          <Input
            id="import-warehouse"
            label="Warehouse ID"
            type="number"
            min={1}
            step={1}
            required
            disabled={busy}
            value={warehouseId}
            onChange={(event) => setWarehouseId(event.target.value)}
          />
          <Input
            key={type}
            id="import-csv"
            label={`${format.label} CSV`}
            type="file"
            required
            accept=".csv,text/csv"
            disabled={busy}
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
          />
          <Button type="submit" disabled={busy || !file} loading={submit.isPending}>
            Import {format.label.toLowerCase()}
          </Button>
        </form>
        {submit.isError && (
          <Alert tone="error" title="Upload failed">
            {submit.error instanceof ApiError
              ? submit.error.message
              : 'Try uploading the file again.'}
          </Alert>
        )}
      </Card>
      {jobId !== null && (
        <Card className="panel">
          <h2>Import #{jobId}</h2>
          {result.isError && <Alert tone="error">Unable to read import progress.</Alert>}
          {!job && !result.isError && <p role="status">Loading import progress…</p>}
          {job && (
            <>
              <p role="status">
                {job.fileName} · {job.status} · {processed} / {job.total}
              </p>
              <progress
                aria-label="Rows processed"
                value={processed}
                max={Math.max(job.total, 1)}
              />
              <p>
                Added {job.imported} · Skipped {job.skipped} · Errors {job.failed}
              </p>
              {job.failureReason && <Alert tone="error">{job.failureReason}</Alert>}
              {job.errors.length > 0 && (
                <div className="tablewrap" role="region" aria-label="Import errors" tabIndex={0}>
                  <table>
                    <thead>
                      <tr>
                        <SortableHeader
                          column="line"
                          label="Line"
                          sort={sort}
                          onSort={changeSort}
                        />
                        <SortableHeader
                          column="reason"
                          label="Reason"
                          sort={sort}
                          onSort={changeSort}
                        />
                      </tr>
                    </thead>
                    <tbody>
                      {errors.map((error) => (
                        <tr key={error.line}>
                          <td>{error.line}</td>
                          <td>{error.reason}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </>
          )}
        </Card>
      )}
    </>
  );
}
