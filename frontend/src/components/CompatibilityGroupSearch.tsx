import { useEffect, useState, type KeyboardEvent } from 'react';
import Input from './ui/Input';
import Button from './ui/Button';
import type { CompatibilityGroup } from '../services/productCatalogService';

export type GroupSelection = { id: number | null; search: string | null };

const label = (group: CompatibilityGroup) => `${group.code} — ${group.name}`;

export default function CompatibilityGroupSearch({
  groups,
  selection,
  onChange,
  disabled,
}: {
  groups: CompatibilityGroup[];
  selection: GroupSelection;
  onChange: (selection: GroupSelection) => void;
  disabled: boolean;
}) {
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  const selected = groups.find((group) => group.id === selection.id);
  const query = selection.search ?? '';
  const search = query.trim().toLowerCase();
  const matches = groups.filter((group) => label(group).toLowerCase().includes(search));
  const expanded = open && !disabled && matches.length > 0;
  const activeOption = expanded && active >= 0 ? matches[active] : undefined;

  useEffect(() => {
    if (activeOption) {
      document
        .getElementById(`compatibility-group-option-${activeOption.id}`)
        ?.scrollIntoView?.({ block: 'nearest' });
    }
  }, [activeOption]);

  function choose(group: CompatibilityGroup) {
    onChange({ id: group.id, search: null });
    setOpen(false);
    setActive(-1);
  }

  function keyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      setOpen(true);
      if (matches.length) {
        const last = matches.length - 1;
        setActive((previous) =>
          !expanded || previous < 0 || previous > last
            ? event.key === 'ArrowDown'
              ? 0
              : last
            : event.key === 'ArrowDown'
              ? Math.min(last, previous + 1)
              : Math.max(0, previous - 1),
        );
      }
    } else if (event.key === 'Enter' && open) {
      // Enter is for selecting a suggestion, not accidentally submitting the product.
      event.preventDefault();
      if (activeOption) choose(activeOption);
    } else if (event.key === 'Escape' && open) {
      event.preventDefault();
      setOpen(false);
      setActive(-1);
    }
  }

  return (
    <div className="compatibility-search">
      <Input
        id="compatibility-group-search"
        label="Compatibility group"
        role="combobox"
        aria-autocomplete="list"
        aria-expanded={expanded}
        aria-controls={expanded ? 'compatibility-group-options' : undefined}
        aria-activedescendant={
          activeOption ? `compatibility-group-option-${activeOption.id}` : undefined
        }
        autoComplete="off"
        placeholder="Search by group code or name"
        hint="Optional. Select a group to apply its configured compatibility rules."
        disabled={disabled}
        value={selection.search ?? (selected ? label(selected) : '')}
        onFocus={() => {
          setOpen(true);
          setActive(-1);
        }}
        onClick={() => setOpen(true)}
        onBlur={() => {
          setOpen(false);
          setActive(-1);
        }}
        onChange={(event) => {
          const value = event.target.value;
          onChange({ id: null, search: value === '' ? null : value });
          setOpen(true);
          setActive(-1);
        }}
        onKeyDown={keyDown}
      />
      {expanded && (
        <ul
          className="compatibility-options"
          id="compatibility-group-options"
          role="listbox"
          aria-label="Matching compatibility groups"
        >
          {matches.map((group) => (
            <li
              id={`compatibility-group-option-${group.id}`}
              key={group.id}
              role="option"
              aria-selected={selection.id === group.id}
              className={activeOption?.id === group.id ? 'compatibility-option--active' : undefined}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => choose(group)}
            >
              {label(group)}
            </li>
          ))}
        </ul>
      )}
      {open && !disabled && matches.length === 0 && (
        <p className="ui-hint" role="status">
          {groups.length
            ? 'No matching compatibility groups.'
            : 'No compatibility groups in this warehouse.'}
        </p>
      )}
      {(selection.id !== null || selection.search !== null) && (
        <Button
          type="button"
          variant="secondary"
          disabled={disabled}
          onClick={() => {
            onChange({ id: null, search: null });
            setOpen(false);
            setActive(-1);
          }}
        >
          Clear compatibility group
        </Button>
      )}
    </div>
  );
}
