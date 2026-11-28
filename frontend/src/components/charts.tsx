import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ComposedChart,
  Line,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import clsx from 'clsx';
import { compactMoney, money, periodLabel, shortDate } from '../lib/format';
import type { SeriesResult, TrendPoint } from '../lib/types';

export const CHART_COLORS = [
  '#2563eb',
  '#0d9488',
  '#d97706',
  '#7c3aed',
  '#e11d48',
  '#0891b2',
  '#65a30d',
  '#db2777',
  '#475569',
  '#f59e0b',
];

const axisStyle = {
  fontSize: 10.5,
  fill: '#94a3b8',
  fontFamily: 'Inter Variable, sans-serif',
};

interface TooltipEntry {
  name?: string;
  value?: number | string;
  color?: string;
  fill?: string;
  dataKey?: string | number;
}

function ChartTooltip({
  active,
  payload,
  label,
}: {
  active?: boolean;
  payload?: TooltipEntry[];
  label?: string | number;
}) {
  if (!active || !payload || payload.length === 0) {
    return null;
  }
  return (
    <div className="rounded-lg border border-line bg-white/97 px-2.5 py-2 shadow-[0_10px_30px_-12px_rgba(15,23,42,0.35)] backdrop-blur">
      <div className="mb-1 text-[10px] font-semibold uppercase tracking-[0.08em] text-muted">
        {String(label ?? '')}
      </div>
      <div className="space-y-0.5">
        {payload.map((entry, index) => (
          <div key={index} className="flex items-center justify-between gap-5 text-[11.5px]">
            <span className="flex items-center gap-1.5 text-slate-600">
              <span
                className="h-2 w-2 shrink-0 rounded-[2px]"
                style={{ background: entry.color ?? entry.fill ?? '#94a3b8' }}
              />
              {entry.name}
            </span>
            <span className="num font-semibold text-ink">{money(Number(entry.value ?? 0))}</span>
          </div>
        ))}
      </div>
    </div>
  );
}

export function TrendBarChart({
  data,
  height = 268,
  showBudget = true,
}: {
  data: TrendPoint[];
  height?: number;
  showBudget?: boolean;
}) {
  const chartData = data.map((point) => ({
    ...point,
    label: shortDate(point.date),
    budget: point.budget ?? null,
  }));
  return (
    <ResponsiveContainer width="100%" height={height}>
      <ComposedChart data={chartData} margin={{ top: 8, right: 8, left: 0, bottom: 0 }} barCategoryGap="18%">
        <CartesianGrid stroke="#eef2f7" vertical={false} />
        <XAxis
          dataKey="label"
          tick={axisStyle}
          tickLine={false}
          axisLine={false}
          minTickGap={38}
          dy={6}
        />
        <YAxis
          tick={axisStyle}
          tickLine={false}
          axisLine={false}
          width={48}
          tickFormatter={(value) => compactMoney(Number(value))}
        />
        <Tooltip content={<ChartTooltip />} cursor={{ fill: '#f1f5f9' }} />
        <Bar dataKey="cost" name="Net cost" fill="#2563eb" radius={[3, 3, 0, 0]} maxBarSize={22} />
        {showBudget ? (
          <Line
            type="monotone"
            dataKey="budget"
            name="Daily budget"
            stroke="#94a3b8"
            strokeWidth={1.4}
            strokeDasharray="5 4"
            dot={false}
            connectNulls
          />
        ) : null}
      </ComposedChart>
    </ResponsiveContainer>
  );
}

export function StackedSeriesChart({
  result,
  kind = 'area',
  height = 300,
}: {
  result: SeriesResult;
  kind?: 'area' | 'bar';
  height?: number;
}) {
  const labels = result.groups.map((group) => group.label);
  const data = result.periods.map((period, index) => {
    const row: Record<string, string | number> = {
      period,
      label: periodLabel(period, result.granularity),
    };
    result.groups.forEach((group) => {
      row[group.label] = group.points[index]?.cost ?? 0;
    });
    return row;
  });

  if (kind === 'bar') {
    return (
      <ResponsiveContainer width="100%" height={height}>
        <BarChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }} barCategoryGap="22%">
          <CartesianGrid stroke="#eef2f7" vertical={false} />
          <XAxis dataKey="label" tick={axisStyle} tickLine={false} axisLine={false} minTickGap={16} dy={6} />
          <YAxis
            tick={axisStyle}
            tickLine={false}
            axisLine={false}
            width={48}
            tickFormatter={(value) => compactMoney(Number(value))}
          />
          <Tooltip content={<ChartTooltip />} cursor={{ fill: '#f1f5f9' }} />
          {labels.map((label, index) => (
            <Bar
              key={label}
              dataKey={label}
              stackId="spend"
              fill={CHART_COLORS[index % CHART_COLORS.length]}
              maxBarSize={38}
              radius={index === labels.length - 1 ? [3, 3, 0, 0] : [0, 0, 0, 0]}
            />
          ))}
        </BarChart>
      </ResponsiveContainer>
    );
  }

  return (
    <ResponsiveContainer width="100%" height={height}>
      <AreaChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
        <defs>
          {labels.map((label, index) => (
            <linearGradient key={label} id={`series-${index}`} x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor={CHART_COLORS[index % CHART_COLORS.length]} stopOpacity={0.28} />
              <stop offset="100%" stopColor={CHART_COLORS[index % CHART_COLORS.length]} stopOpacity={0.03} />
            </linearGradient>
          ))}
        </defs>
        <CartesianGrid stroke="#eef2f7" vertical={false} />
        <XAxis dataKey="label" tick={axisStyle} tickLine={false} axisLine={false} minTickGap={20} dy={6} />
        <YAxis
          tick={axisStyle}
          tickLine={false}
          axisLine={false}
          width={48}
          tickFormatter={(value) => compactMoney(Number(value))}
        />
        <Tooltip content={<ChartTooltip />} cursor={{ stroke: '#cbd5e1', strokeDasharray: '3 3' }} />
        {labels.map((label, index) => (
          <Area
            key={label}
            type="monotone"
            dataKey={label}
            stackId="spend"
            stroke={CHART_COLORS[index % CHART_COLORS.length]}
            strokeWidth={1.8}
            fill={`url(#series-${index})`}
            dot={false}
          />
        ))}
      </AreaChart>
    </ResponsiveContainer>
  );
}

export function DonutChart({
  data,
  total,
  height = 190,
  centerLabel = 'Total',
}: {
  data: { label: string; value: number; color: string }[];
  total: string;
  height?: number;
  centerLabel?: string;
}) {
  return (
    <div className="relative" style={{ height }}>
      <ResponsiveContainer width="100%" height={height}>
        <PieChart>
          <Pie
            data={data}
            dataKey="value"
            nameKey="label"
            innerRadius="62%"
            outerRadius="88%"
            paddingAngle={2}
            stroke="none"
            startAngle={90}
            endAngle={-270}
          >
            {data.map((entry) => (
              <Cell key={entry.label} fill={entry.color} />
            ))}
          </Pie>
          <Tooltip content={<ChartTooltip />} />
        </PieChart>
      </ResponsiveContainer>
      <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
        <span className="text-[9.5px] font-semibold uppercase tracking-[0.12em] text-faint">
          {centerLabel}
        </span>
        <span className="num text-[18px] font-semibold tracking-tight text-ink">{total}</span>
      </div>
    </div>
  );
}

export function Sparkline({
  values,
  width = 96,
  height = 26,
  className,
}: {
  values: number[];
  width?: number;
  height?: number;
  className?: string;
}) {
  if (!values.length || values.every((value) => value === 0)) {
    return <div className={clsx('h-[26px] w-full', className)} />;
  }
  const max = Math.max(...values);
  const min = Math.min(...values);
  const span = max - min || 1;
  const step = values.length > 1 ? width / (values.length - 1) : width;
  const pad = 3;
  const points = values.map((value, index) => {
    const x = index * step;
    const y = height - pad - ((value - min) / span) * (height - pad * 2);
    return [x, y] as const;
  });
  const path = points.map(([x, y]) => `${x.toFixed(1)},${y.toFixed(1)}`).join(' ');
  const rising = values[values.length - 1] >= values[0];
  const stroke = rising ? '#e11d48' : '#059669';
  return (
    <svg width={width} height={height} viewBox={`0 0 ${width} ${height}`} className={className}>
      <polyline points={path} fill="none" stroke={stroke} strokeWidth={1.5} strokeLinejoin="round" strokeLinecap="round" />
      <circle
        cx={points[points.length - 1][0]}
        cy={points[points.length - 1][1]}
        r={1.8}
        fill={stroke}
      />
    </svg>
  );
}

export function MiniArea({
  values,
  color,
  height = 54,
}: {
  values: number[];
  color: string;
  height?: number;
}) {
  const data = values.map((value, index) => ({ index, value }));
  return (
    <ResponsiveContainer width="100%" height={height}>
      <AreaChart data={data} margin={{ top: 4, right: 0, left: 0, bottom: 0 }}>
        <defs>
          <linearGradient id={`mini-${color.replace('#', '')}`} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor={color} stopOpacity={0.25} />
            <stop offset="100%" stopColor={color} stopOpacity={0.01} />
          </linearGradient>
        </defs>
        <Area
          type="monotone"
          dataKey="value"
          stroke={color}
          strokeWidth={1.5}
          fill={`url(#mini-${color.replace('#', '')})`}
          dot={false}
          isAnimationActive={false}
        />
      </AreaChart>
    </ResponsiveContainer>
  );
}

export function SeriesLegend({
  items,
}: {
  items: { label: string; color: string; value?: string; share?: number }[];
}) {
  return (
    <div className="flex flex-wrap gap-x-4 gap-y-1.5">
      {items.map((item) => (
        <div key={item.label} className="flex min-w-0 items-center gap-1.5 text-[11px]">
          <span className="h-2 w-2 shrink-0 rounded-[2px]" style={{ background: item.color }} />
          <span className="truncate text-slate-600">{item.label}</span>
          {item.value ? <span className="num shrink-0 font-medium text-ink">{item.value}</span> : null}
        </div>
      ))}
    </div>
  );
}
