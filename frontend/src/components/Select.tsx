import { useEffect, useMemo, useRef, useState } from 'react';
import type { LucideIcon } from 'lucide-react';
import { CalendarDays, Check, ChevronDown, Search, X } from 'lucide-react';
import clsx from 'clsx';
import { endOfMonth, format, parseISO, startOfMonth, startOfYear, subDays, subMonths } from 'date-fns';
import { rangeLabel } from '../lib/format';

export interface SelectOption {
  value: string;
  label: string;
}

function useOutside<T extends HTMLElement>(onOutside: () => void) {
  const ref = useRef<T>(null);
  useEffect(() => {
    const handler = (event: MouseEvent) => {
      if (ref.current && !ref.current.contains(event.target as Node)) {
        onOutside();
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, [onOutside]);
  return ref;
}

export function MultiSelect({
  options,
  selected,
  onChange,
  placeholder,
  icon: Icon,
  searchable,
  align = 'left',
  className,
}: {
  options: SelectOption[];
  selected: string[];
  onChange: (values: string[]) => void;
  placeholder: string;
  icon?: LucideIcon;
  searchable?: boolean;
  align?: 'left' | 'right';
  className?: string;
}) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const ref = useOutside<HTMLDivElement>(() => setOpen(false));

  const filtered = useMemo(() => {
    if (!query.trim()) {
      return options;
    }
    const needle = query.toLowerCase();
    return options.filter((option) => option.label.toLowerCase().includes(needle));
  }, [options, query]);

  const label =
    selected.length === 0
      ? placeholder
      : selected.length === 1
        ? (options.find((option) => option.value === selected[0])?.label ?? selected[0])
        : `${selected.length} selected`;

  const toggle = (value: string) => {
    if (selected.includes(value)) {
      onChange(selected.filter((item) => item !== value));
    } else {
      onChange([...selected, value]);
    }
  };

  return (
    <div className={clsx('relative', className)} ref={ref}>
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        className={clsx(
          'focus-ring inline-flex h-8 max-w-[210px] items-center gap-1.5 rounded-lg border bg-panel px-2.5 text-[12px] transition-colors',
          selected.length > 0 ? 'border-slate-300 text-ink' : 'border-line text-slate-600 hover:bg-slate-50',
        )}
      >
        {Icon ? <Icon className="h-3.5 w-3.5 shrink-0 text-slate-500" strokeWidth={1.9} /> : null}
        <span className="truncate">{label}</span>
        {selected.length > 0 ? (
          <span className="grid h-4 min-w-4 place-items-center rounded bg-slate-100 px-1 text-[9.5px] font-semibold text-slate-600">
            {selected.length}
          </span>
        ) : null}
        <ChevronDown className="h-3.5 w-3.5 shrink-0 text-slate-400" />
      </button>

      {open ? (
        <div
          className={clsx(
            'animate-in absolute top-full z-50 mt-1.5 w-[270px] rounded-xl border border-line bg-panel p-1.5 shadow-[0_16px_40px_-16px_rgba(15,23,42,0.3)]',
            align === 'right' ? 'right-0' : 'left-0',
          )}
        >
          {searchable && options.length > 7 ? (
            <div className="relative mb-1">
              <Search className="absolute left-2 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-faint" />
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="Filter options"
                className="focus-ring h-8 w-full rounded-lg border border-line bg-white pl-7 pr-2 text-[12px]"
              />
            </div>
          ) : null}
          <div className="max-h-[260px] overflow-auto scroll-area">
            {filtered.length === 0 ? (
              <div className="px-2 py-3 text-center text-[11.5px] text-muted">No matches</div>
            ) : (
              filtered.map((option) => {
                const active = selected.includes(option.value);
                return (
                  <button
                    key={option.value}
                    type="button"
                    onClick={() => toggle(option.value)}
                    className="flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-[12px] text-slate-700 hover:bg-slate-50"
                  >
                    <span
                      className={clsx(
                        'grid h-4 w-4 shrink-0 place-items-center rounded border',
                        active ? 'border-brand bg-brand text-white' : 'border-slate-300 bg-white',
                      )}
                    >
                      {active ? <Check className="h-3 w-3" strokeWidth={3} /> : null}
                    </span>
                    <span className="truncate">{option.label}</span>
                  </button>
                );
              })
            )}
          </div>
          <div className="mt-1 flex items-center justify-between border-t border-line px-1 pt-1.5">
            <button
              type="button"
              onClick={() => onChange([])}
              className="rounded px-1.5 py-1 text-[11px] font-medium text-muted hover:bg-slate-50 hover:text-ink"
            >
              Clear
            </button>
            <button
              type="button"
              onClick={() => onChange(filtered.map((option) => option.value))}
              className="rounded px-1.5 py-1 text-[11px] font-medium text-brand hover:bg-blue-50"
            >
              Select all
            </button>
          </div>
        </div>
      ) : null}
    </div>
  );
}

export function Select({
  value,
  onChange,
  options,
  className,
}: {
  value: string;
  onChange: (value: string) => void;
  options: SelectOption[];
  className?: string;
}) {
  return (
    <div className={clsx('relative inline-flex', className)}>
      <select
        value={value}
        onChange={(event) => onChange(event.target.value)}
        className="focus-ring h-8 w-full appearance-none rounded-lg border border-line bg-panel pl-2.5 pr-7 text-[12px] text-ink hover:bg-slate-50"
      >
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      <ChevronDown className="pointer-events-none absolute right-2 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
    </div>
  );
}

export function DateRangePicker({
  from,
  to,
  min,
  max,
  onChange,
}: {
  from: string;
  to: string;
  min: string;
  max: string;
  onChange: (from: string, to: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const ref = useOutside<HTMLDivElement>(() => setOpen(false));
  const anchor = parseISO(max);

  const clamp = (value: string) => (value < min ? min : value > max ? max : value);
  const iso = (date: Date) => format(date, 'yyyy-MM-dd');

  const presets = [
    { label: 'Last 7 days', from: iso(subDays(anchor, 6)), to: max },
    { label: 'Last 30 days', from: iso(subDays(anchor, 29)), to: max },
    { label: 'Last 90 days', from: iso(subDays(anchor, 89)), to: max },
    { label: 'Month to date', from: iso(startOfMonth(anchor)), to: max },
    {
      label: 'Previous month',
      from: iso(startOfMonth(subMonths(anchor, 1))),
      to: iso(endOfMonth(subMonths(anchor, 1))),
    },
    { label: 'Year to date', from: iso(startOfYear(anchor)), to: max },
    { label: 'Last 12 months', from: iso(startOfMonth(subMonths(anchor, 11))), to: max },
    { label: 'All time', from: min, to: max },
  ].map((preset) => ({ ...preset, from: clamp(preset.from), to: clamp(preset.to) }));

  return (
    <div className="relative" ref={ref}>
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        className="focus-ring inline-flex h-8 items-center gap-1.5 rounded-lg border border-line bg-panel px-2.5 text-[12px] text-ink transition-colors hover:bg-slate-50"
      >
        <CalendarDays className="h-3.5 w-3.5 text-slate-500" strokeWidth={1.9} />
        <span className="num">{rangeLabel(from, to)}</span>
        <ChevronDown className="h-3.5 w-3.5 text-slate-400" />
      </button>

      {open ? (
        <div className="animate-in absolute left-0 top-full z-50 mt-1.5 w-[332px] rounded-xl border border-line bg-panel p-3 shadow-[0_16px_40px_-16px_rgba(15,23,42,0.3)]">
          <div className="mb-2 text-[10.5px] font-semibold uppercase tracking-[0.1em] text-muted">
            Quick ranges
          </div>
          <div className="grid grid-cols-2 gap-1">
            {presets.map((preset) => {
              const active = preset.from === from && preset.to === to;
              return (
                <button
                  key={preset.label}
                  type="button"
                  onClick={() => {
                    onChange(preset.from, preset.to);
                    setOpen(false);
                  }}
                  className={clsx(
                    'rounded-md px-2 py-1.5 text-left text-[11.5px] transition-colors',
                    active ? 'bg-brand-soft font-semibold text-brand' : 'text-slate-600 hover:bg-slate-50',
                  )}
                >
                  {preset.label}
                </button>
              );
            })}
          </div>
          <div className="mt-3 border-t border-line pt-3">
            <div className="mb-2 text-[10.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              Custom range
            </div>
            <div className="flex items-center gap-2">
              <input
                type="date"
                value={from}
                min={min}
                max={to}
                onChange={(event) => {
                  const next = clamp(event.target.value);
                  if (next) {
                    onChange(next, next > to ? next : to);
                  }
                }}
                className="focus-ring h-8 min-w-0 flex-1 rounded-lg border border-line px-2 text-[11.5px]"
              />
              <span className="text-[11px] text-faint">to</span>
              <input
                type="date"
                value={to}
                min={from}
                max={max}
                onChange={(event) => {
                  const next = clamp(event.target.value);
                  if (next) {
                    onChange(next < from ? next : from, next);
                  }
                }}
                className="focus-ring h-8 min-w-0 flex-1 rounded-lg border border-line px-2 text-[11.5px]"
              />
            </div>
          </div>
        </div>
      ) : null}
    </div>
  );
}

export function SearchInput({
  value,
  onChange,
  placeholder = 'Search',
  className,
}: {
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  className?: string;
}) {
  return (
    <div className={clsx('relative', className)}>
      <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-faint" />
      <input
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
        className="focus-ring h-8 w-full rounded-lg border border-line bg-panel pl-8 pr-7 text-[12px] placeholder:text-faint"
      />
      {value ? (
        <button
          type="button"
          onClick={() => onChange('')}
          className="absolute right-1.5 top-1/2 grid h-5 w-5 -translate-y-1/2 place-items-center rounded text-slate-400 hover:bg-slate-100 hover:text-slate-600"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      ) : null}
    </div>
  );
}
