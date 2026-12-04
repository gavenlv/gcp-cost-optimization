import { differenceInCalendarDays, format, parseISO } from 'date-fns';

const fullCurrency = new Intl.NumberFormat('en-US', {
  style: 'currency',
  currency: 'USD',
  maximumFractionDigits: 0,
});

const preciseCurrency = new Intl.NumberFormat('en-US', {
  style: 'currency',
  currency: 'USD',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const plainNumber = new Intl.NumberFormat('en-GB');

export function money(value: number, precise = false): string {
  if (!Number.isFinite(value)) {
    return '—';
  }
  return precise ? preciseCurrency.format(value) : fullCurrency.format(value);
}

export function compactMoney(value: number): string {
  if (!Number.isFinite(value)) {
    return '—';
  }
  const abs = Math.abs(value);
  if (abs >= 1_000_000) {
    return `$${(value / 1_000_000).toFixed(abs >= 10_000_000 ? 0 : 1)}M`;
  }
  if (abs >= 10_000) {
    return `$${(value / 1_000).toFixed(0)}k`;
  }
  if (abs >= 1_000) {
    return `$${(value / 1_000).toFixed(1)}k`;
  }
  return `$${Math.round(value)}`;
}

export function signedMoney(value: number): string {
  const sign = value > 0 ? '+' : value < 0 ? '−' : '';
  return `${sign}${money(Math.abs(value))}`;
}

export function number(value: number, digits = 0): string {
  return new Intl.NumberFormat('en-GB', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(value);
}

export function percent(value: number, digits = 1): string {
  return `${value.toFixed(digits)}%`;
}

/** Formats a GB quantity as GB or TB with sensible precision. */
export function formatStorage(gb: number): string {
  if (!Number.isFinite(gb)) {
    return '—';
  }
  const abs = Math.abs(gb);
  if (abs >= 1_000) {
    const tb = gb / 1_000;
    return `${tb.toFixed(tb >= 10 ? 1 : 2)} TB`;
  }
  if (abs >= 10) {
    return `${Math.round(gb)} GB`;
  }
  return `${gb.toFixed(1)} GB`;
}

export function signedPercent(value: number, digits = 1): string {
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(digits)}%`;
}

export function dateLabel(iso: string): string {
  try {
    return format(parseISO(iso), 'd MMM yyyy');
  } catch {
    return iso;
  }
}

export function shortDate(iso: string): string {
  try {
    return format(parseISO(iso), 'd MMM');
  } catch {
    return iso;
  }
}

export function rangeLabel(from: string, to: string): string {
  const start = parseISO(from);
  const end = parseISO(to);
  if (start.getFullYear() === end.getFullYear()) {
    if (start.getMonth() === end.getMonth()) {
      return `${format(start, 'd')}–${format(end, 'd MMM yyyy')}`;
    }
    return `${format(start, 'd MMM')} – ${format(end, 'd MMM yyyy')}`;
  }
  return `${format(start, 'd MMM yyyy')} – ${format(end, 'd MMM yyyy')}`;
}

export function periodLabel(period: string, granularity: string): string {
  if (!period) {
    return '';
  }
  try {
    if (granularity === 'month') {
      return format(parseISO(`${period}-01`), 'MMM yyyy');
    }
    if (granularity === 'week') {
      const [year, week] = period.split('-W');
      return `W${week} ${year}`;
    }
    return shortDate(period);
  } catch {
    return period;
  }
}

export function relativeDays(iso: string, reference: string): string {
  const diff = differenceInCalendarDays(parseISO(reference), parseISO(iso));
  if (diff <= 0) {
    return 'today';
  }
  if (diff === 1) {
    return 'yesterday';
  }
  return `${diff} days ago`;
}

export function humanize(value: string): string {
  if (!value) {
    return '';
  }
  return value
    .replace(/[-_]/g, ' ')
    .replace(/\b\w/g, (character) => character.toUpperCase());
}

export function modelLabel(value: string): string {
  switch (value) {
    case 'on-demand':
      return 'On-demand';
    case 'commit-1y':
      return 'Committed · 1y';
    case 'commit-3y':
      return 'Committed · 3y';
    case 'spot':
      return 'Spot';
    case 'sustained':
      return 'Sustained use';
    case 'autopilot':
      return 'GKE Autopilot';
    case 'edition':
      return 'BQ editions';
    default:
      return humanize(value);
  }
}

export function environmentLabel(value: string): string {
  if (value === 'production') {
    return 'Production';
  }
  return humanize(value);
}

export function regionLabel(value: string): string {
  switch (value) {
    case 'eu-west2':
      return 'London (eu-west2)';
    case 'eu-west1':
      return 'Belgium (eu-west1)';
    case 'EU':
      return 'EU multi-region';
    case 'global':
      return 'Global';
    default:
      return value;
  }
}

export function truncate(value: string, max = 42): string {
  return value.length > max ? `${value.slice(0, max - 1)}…` : value;
}

export function prettyNumber(value: number): string {
  return plainNumber.format(value);
}
