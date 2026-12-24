import type { SortState } from '../../utils/tableSort';
import './SortableHeader.css';

export default function SortableHeader<K extends string>({
  column,
  label,
  sort,
  onSort,
}: {
  column: K;
  label: string;
  sort: SortState<K>;
  onSort: (column: K) => void;
}) {
  const active = sort.key === column;
  return (
    <th
      scope="col"
      className="sortable-header"
      aria-sort={active ? (sort.descending ? 'descending' : 'ascending') : undefined}
    >
      <button type="button" className="sortable-header-button" onClick={() => onSort(column)}>
        {label}
        <span aria-hidden="true">{active ? (sort.descending ? '↓' : '↑') : '↕'}</span>
      </button>
    </th>
  );
}
