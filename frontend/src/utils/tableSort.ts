import { useState } from 'react';

export type SortState<K extends string> = { key: K; descending: boolean };
export type SortValue = string | number | null | undefined;

const collator = new Intl.Collator('en', { numeric: true, sensitivity: 'base' });
export function compareLabels(a: string, b: string) {
  return collator.compare(a, b);
}

const missing = (value: SortValue) =>
  value == null || (typeof value === 'number' && !Number.isFinite(value));

/** Sort a copy of the input. Missing values stay last in both directions. */
export function sortRows<T, K extends string>(
  rows: readonly T[],
  sort: SortState<K>,
  value: (row: T, key: K) => SortValue,
  tieBreak?: (a: T, b: T) => number,
): T[] {
  return [...rows].sort((a, b) => {
    const first = value(a, sort.key);
    const second = value(b, sort.key);
    const firstMissing = missing(first);
    const secondMissing = missing(second);
    if (firstMissing || secondMissing) {
      return Number(firstMissing) - Number(secondMissing) || (tieBreak?.(a, b) ?? 0);
    }
    const difference =
      typeof first === 'number' && typeof second === 'number'
        ? first - second
        : compareLabels(String(first), String(second));
    return difference * (sort.descending ? -1 : 1) || (tieBreak?.(a, b) ?? 0);
  });
}

export function useTableSort<K extends string>(initialKey: K) {
  const [sort, setSort] = useState<SortState<K>>({ key: initialKey, descending: false });
  function changeSort(key: K) {
    setSort((previous) => ({
      key,
      descending: key === previous.key && !previous.descending,
    }));
  }
  return { sort, changeSort, setSort };
}
