import type { ButtonHTMLAttributes, ReactNode } from 'react';
import clsx from 'clsx';
import { ArrowDownRight, ArrowUpRight, Minus } from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import { signedPercent } from '../lib/format';

export function Card({ className, children }: { className?: string; children: ReactNode }) {
  return <div className={clsx('panel', className)}>{children}</div>;
}

export function CardHeader({
  title,
  subtitle,
  actions,
  className,
}: {
  title: ReactNode;
  subtitle?: ReactNode;
  actions?: ReactNode;
  className?: string;
}) {
  return (
    <div className={clsx('flex items-start justify-between gap-4 px-4 pt-4', className)}>
      <div className="min-w-0">
        <h3 className="text-[13px] font-semibold tracking-tight text-ink">{title}</h3>
        {subtitle ? <p className="mt-0.5 text-[11.5px] text-muted">{subtitle}</p> : null}
      </div>
      {actions ? <div className="flex shrink-0 items-center gap-2">{actions}</div> : null}
    </div>
  );
}

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string;
  title: string;
  description?: string;
  actions?: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
      <div>
        {eyebrow ? (
          <div className="mb-1 text-[10.5px] font-semibold uppercase tracking-[0.14em] text-faint">
            {eyebrow}
          </div>
        ) : null}
        <h1 className="text-[21px] font-semibold tracking-[-0.01em] text-ink">{title}</h1>
        {description ? <p className="mt-1 max-w-3xl text-[12.5px] text-muted">{description}</p> : null}
      </div>
      {actions ? <div className="flex flex-wrap items-center gap-2">{actions}</div> : null}
    </div>
  );
}

const badgeTones = {
  slate: 'border-slate-200 bg-slate-50 text-slate-600',
  blue: 'border-blue-100 bg-blue-50 text-blue-700',
  green: 'border-emerald-100 bg-emerald-50 text-emerald-700',
  amber: 'border-amber-200 bg-amber-50 text-amber-700',
  red: 'border-rose-100 bg-rose-50 text-rose-700',
  violet: 'border-violet-100 bg-violet-50 text-violet-700',
  teal: 'border-teal-100 bg-teal-50 text-teal-700',
} as const;

export type BadgeTone = keyof typeof badgeTones;

export function Badge({
  tone = 'slate',
  children,
  className,
}: {
  tone?: BadgeTone;
  children: ReactNode;
  className?: string;
}) {
  return (
    <span
      className={clsx(
        'inline-flex items-center gap-1 rounded-md border px-1.5 py-0.5 text-[10.5px] font-medium leading-tight',
        badgeTones[tone],
        className,
      )}
    >
      {children}
    </span>
  );
}

export function statusTone(status: string): BadgeTone {
  switch (status.toLowerCase()) {
    case 'open':
      return 'blue';
    case 'accepted':
      return 'green';
    case 'implemented':
      return 'teal';
    case 'dismissed':
      return 'slate';
    case 'over':
      return 'red';
    case 'at-risk':
      return 'amber';
    case 'on-track':
      return 'green';
    case 'production':
      return 'blue';
    case 'staging':
      return 'violet';
    case 'development':
      return 'amber';
    case 'test':
      return 'slate';
    default:
      return 'slate';
  }
}

export function Delta({
  value,
  suffix = 'vs previous period',
  goodWhenPositive = false,
  className,
}: {
  value: number;
  suffix?: string;
  goodWhenPositive?: boolean;
  className?: string;
}) {
  const flat = Math.abs(value) < 0.05;
  const positive = value > 0;
  const good = goodWhenPositive ? positive : !positive;
  const tone = flat ? 'text-slate-500' : good ? 'text-emerald-600' : 'text-rose-600';
  const Icon = flat ? Minus : positive ? ArrowUpRight : ArrowDownRight;
  return (
    <span className={clsx('inline-flex items-center gap-1 text-[11.5px]', className)}>
      <span className={clsx('inline-flex items-center gap-0.5 font-semibold', tone)}>
        <Icon className="h-3.5 w-3.5" strokeWidth={2.2} />
        {flat ? 'flat' : signedPercent(value)}
      </span>
      {suffix ? <span className="text-muted">{suffix}</span> : null}
    </span>
  );
}

const kpiAccents = {
  blue: 'bg-blue-50 text-blue-600',
  green: 'bg-emerald-50 text-emerald-600',
  amber: 'bg-amber-50 text-amber-600',
  violet: 'bg-violet-50 text-violet-600',
  slate: 'bg-slate-100 text-slate-600',
} as const;

export function KpiCard({
  label,
  value,
  icon: Icon,
  accent = 'blue',
  delta,
  deltaSuffix,
  goodWhenPositive,
  footer,
}: {
  label: string;
  value: ReactNode;
  icon: LucideIcon;
  accent?: keyof typeof kpiAccents;
  delta?: number;
  deltaSuffix?: string;
  goodWhenPositive?: boolean;
  footer?: ReactNode;
}) {
  return (
    <div className="panel flex flex-col justify-between gap-3 p-4">
      <div className="flex items-start justify-between gap-2">
        <span className="text-[10.5px] font-semibold uppercase tracking-[0.11em] text-muted">
          {label}
        </span>
        <span className={clsx('grid h-7 w-7 place-items-center rounded-lg', kpiAccents[accent])}>
          <Icon className="h-4 w-4" strokeWidth={1.9} />
        </span>
      </div>
      <div>
        <div className="num text-[25px] font-semibold leading-none tracking-[-0.02em] text-ink">
          {value}
        </div>
        <div className="mt-2 flex flex-wrap items-center gap-x-2 gap-y-1">
          {delta !== undefined ? (
            <Delta value={delta} suffix={deltaSuffix} goodWhenPositive={goodWhenPositive} />
          ) : null}
          {footer}
        </div>
      </div>
    </div>
  );
}

const buttonVariants = {
  primary: 'bg-ink text-white hover:bg-slate-800 border border-ink',
  secondary: 'border border-line bg-panel text-ink hover:bg-slate-50',
  ghost: 'border border-transparent text-muted hover:bg-slate-100 hover:text-ink',
  danger: 'border border-rose-600 bg-rose-600 text-white hover:bg-rose-700',
  success: 'border border-emerald-600 bg-emerald-600 text-white hover:bg-emerald-700',
} as const;

const buttonSizes = {
  xs: 'h-7 px-2 text-[11px] gap-1 rounded-md',
  sm: 'h-8 px-3 text-[12px] gap-1.5 rounded-lg',
  md: 'h-9 px-4 text-[12.5px] gap-2 rounded-lg',
} as const;

export function buttonClass(
  variant: keyof typeof buttonVariants = 'secondary',
  size: keyof typeof buttonSizes = 'sm',
  className?: string,
) {
  return clsx(
    'focus-ring inline-flex items-center justify-center font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-50',
    buttonVariants[variant],
    buttonSizes[size],
    className,
  );
}

export function Button({
  variant = 'secondary',
  size = 'sm',
  className,
  children,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: keyof typeof buttonVariants;
  size?: keyof typeof buttonSizes;
}) {
  return (
    <button className={buttonClass(variant, size, className)} {...rest}>
      {children}
    </button>
  );
}

export function Segmented<T extends string>({
  options,
  value,
  onChange,
  className,
}: {
  options: { value: T; label: string }[];
  value: T;
  onChange: (value: T) => void;
  className?: string;
}) {
  return (
    <div className={clsx('inline-flex items-center rounded-lg bg-slate-100/80 p-0.5', className)}>
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          onClick={() => onChange(option.value)}
          className={clsx(
            'focus-ring rounded-[7px] px-2.5 py-1 text-[11.5px] font-medium transition-colors',
            option.value === value
              ? 'bg-panel text-ink shadow-[0_1px_2px_rgba(15,23,42,0.08)]'
              : 'text-muted hover:text-ink',
          )}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
}

export function Progress({
  value,
  tone = 'blue',
  className,
}: {
  value: number;
  tone?: 'blue' | 'green' | 'amber' | 'red' | 'slate' | 'violet';
  className?: string;
}) {
  const tones = {
    blue: 'bg-blue-500',
    green: 'bg-emerald-500',
    amber: 'bg-amber-500',
    red: 'bg-rose-500',
    slate: 'bg-slate-400',
    violet: 'bg-violet-500',
  };
  return (
    <div className={clsx('h-1.5 w-full overflow-hidden rounded-full bg-slate-100', className)}>
      <div
        className={clsx('h-full rounded-full transition-all', tones[tone])}
        style={{ width: `${Math.max(0, Math.min(100, value))}%` }}
      />
    </div>
  );
}

export function utilTone(value: number | null): 'red' | 'amber' | 'green' | 'blue' | 'slate' {
  if (value === null) {
    return 'slate';
  }
  if (value < 10) {
    return 'red';
  }
  if (value < 25) {
    return 'amber';
  }
  if (value < 60) {
    return 'green';
  }
  return 'blue';
}

export function UtilBar({ value, width = 84 }: { value: number | null; width?: number }) {
  if (value === null) {
    return <span className="text-[11px] text-faint">—</span>;
  }
  return (
    <div className="flex items-center gap-2">
      <div className="h-1.5 overflow-hidden rounded-full bg-slate-100" style={{ width }}>
        <div
          className={clsx(
            'h-full rounded-full',
            value < 10 ? 'bg-rose-500' : value < 25 ? 'bg-amber-500' : value < 60 ? 'bg-emerald-500' : 'bg-blue-500',
          )}
          style={{ width: `${Math.min(100, value)}%` }}
        />
      </div>
      <span className="num w-8 text-right text-[11px] text-slate-600">{Math.round(value)}%</span>
    </div>
  );
}

export function Spinner({ className }: { className?: string }) {
  return (
    <span
      className={clsx(
        'inline-block h-4 w-4 animate-spin rounded-full border-2 border-slate-200 border-t-brand',
        className,
      )}
    />
  );
}

export function LoadingPanel({ label = 'Loading data', height = 240 }: { label?: string; height?: number }) {
  return (
    <div
      className="flex items-center justify-center gap-3 rounded-lg border border-dashed border-line text-[12px] text-muted"
      style={{ height }}
    >
      <Spinner />
      {label}
    </div>
  );
}

export function EmptyState({
  icon: Icon,
  title,
  description,
  action,
}: {
  icon?: LucideIcon;
  title: string;
  description?: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center gap-2 px-6 py-12 text-center">
      {Icon ? (
        <span className="grid h-10 w-10 place-items-center rounded-full bg-slate-100 text-slate-500">
          <Icon className="h-5 w-5" strokeWidth={1.8} />
        </span>
      ) : null}
      <div className="text-[13px] font-semibold text-ink">{title}</div>
      {description ? <div className="max-w-md text-[12px] text-muted">{description}</div> : null}
      {action}
    </div>
  );
}

export function FieldLabel({ children }: { children: ReactNode }) {
  return (
    <span className="mb-1 block text-[10.5px] font-semibold uppercase tracking-[0.1em] text-muted">
      {children}
    </span>
  );
}

export function InlineStat({
  label,
  value,
  tone = 'text-ink',
}: {
  label: string;
  value: ReactNode;
  tone?: string;
}) {
  return (
    <div>
      <div className="text-[10.5px] font-medium uppercase tracking-[0.09em] text-muted">{label}</div>
      <div className={clsx('num mt-0.5 text-[14px] font-semibold', tone)}>{value}</div>
    </div>
  );
}

export function Divider({ className }: { className?: string }) {
  return <div className={clsx('h-px w-full bg-line', className)} />;
}
