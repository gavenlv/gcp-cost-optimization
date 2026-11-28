import { useMemo, useState } from 'react';
import { parseISO, format } from 'date-fns';
import { Activity, CalendarRange, Flame, Layers, TrendingUp } from 'lucide-react';
import { useSeries } from '../lib/api';
import { useFilters } from '../lib/filters';
import { compactMoney, money, percent, periodLabel, rangeLabel, shortDate } from '../lib/format';
import type { SeriesGroup } from '../lib/types';
import {
  Badge,
  Card,
  CardHeader,
  Delta,
  EmptyState,
  LoadingPanel,
  PageHeader,
  Segmented,
  buttonClass,
} from '../components/ui';
import { Select } from '../components/Select';
import { CHART_COLORS, MiniArea, SeriesLegend, Sparkline, StackedSeriesChart } from '../components/charts';

const DIMENSIONS = [
  { value: 'service', label: 'Service' },
  { value: 'project', label: 'Project' },
  { value: 'environment', label: 'Environment' },
  { value: 'usecase', label: 'Use case' },
  { value: 'sku', label: 'SKU' },
  { value: 'region', label: 'Region' },
  { value: 'zone', label: 'Zone' },
  { value: 'pricingModel', label: 'Pricing model' },
];

export default function TrendsPage() {
  const { filter } = useFilters();
  const [dimension, setDimension] = useState('service');
  const [granularity, setGranularity] = useState('month');
  const [chartKind, setChartKind] = useState<'bar' | 'area'>('bar');

  const series = useSeries(filter, {}, { groupBy: [dimension], granularity, top: 10 });
  const result = series.data;

  const derived = useMemo(() => {
    if (!result) {
      return null;
    }
    const periods = result.periods;
    const groups = result.groups;
    const latestIndex = periods.length - 1;
    const previousIndex = latestIndex - 1;
    const latestTotal = groups.reduce((sum, group) => sum + (group.points[latestIndex]?.cost ?? 0), 0);
    const previousTotal = groups.reduce((sum, group) => sum + (group.points[previousIndex]?.cost ?? 0), 0);
    const change = previousTotal > 0 ? ((latestTotal - previousTotal) / previousTotal) * 100 : 0;
    const top = groups[0];
    const fastest = [...groups]
      .filter((group) => group.total > 500)
      .sort((a, b) => b.changePct - a.changePct)[0];
    return {
      latestLabel: periods[latestIndex] ?? '',
      previousLabel: periods[previousIndex] ?? '',
      latestTotal,
      change,
      top,
      fastest,
      maxCell: Math.max(
        1,
        ...groups.flatMap((group) => group.points.map((point) => point.cost)),
      ),
    };
  }, [result]);

  const compactPeriod = (period: string) => {
    if (granularity === 'month') {
      return format(parseISO(`${period}-01`), 'MMM');
    }
    if (granularity === 'week') {
      return period.split('-W')[1] ? `W${period.split('-W')[1]}` : period;
    }
    return shortDate(period);
  };

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Monitor"
        title="Cost trends"
        description="Week-over-week and month-over-month movement for every dimension, with the movers and the concentration behind the curve."
        actions={
          <span className={buttonClass('secondary')}>
            <CalendarRange className="h-3.5 w-3.5" />
            {rangeLabel(filter.from, filter.to)}
          </span>
        }
      />

      <Card>
        <div className="flex flex-wrap items-end gap-4 p-4">
          <div>
            <div className="mb-1 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              Dimension
            </div>
            <Select value={dimension} onChange={setDimension} options={DIMENSIONS} className="w-[160px]" />
          </div>
          <div>
            <div className="mb-1 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              Time bucket
            </div>
            <Segmented
              value={granularity}
              onChange={setGranularity}
              options={[
                { value: 'week', label: 'Weekly' },
                { value: 'month', label: 'Monthly' },
              ]}
            />
          </div>
          <div className="ml-auto flex items-center gap-2 text-[10.5px] text-muted">
            <Layers className="h-3.5 w-3.5" />
            {result ? `${result.periods.length} periods · ${result.groups.length} groups` : 'Loading'}
          </div>
        </div>
      </Card>

      {series.isLoading && !result ? (
        <LoadingPanel height={420} label="Computing trend series" />
      ) : !result || result.groups.length === 0 ? (
        <Card>
          <EmptyState icon={Activity} title="No trend data" description="Adjust the global filters to include spend." />
        </Card>
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <SummaryTile
              label="Spend in range"
              value={money(result.grandTotal)}
              hint={`${result.periods.length} ${granularity === 'month' ? 'months' : 'weeks'} · ${result.lineCount.toLocaleString('en-GB')} lines`}
              icon={CalendarRange}
            />
            <SummaryTile
              label={`Latest ${granularity}`}
              value={money(derived?.latestTotal ?? 0)}
              hint={derived ? `${periodLabel(derived.latestLabel, granularity)}${derived.previousLabel ? ` vs ${periodLabel(derived.previousLabel, granularity)}` : ''}` : ''}
              icon={TrendingUp}
              delta={derived?.change}
            />
            <SummaryTile
              label="Largest group"
              value={derived?.top ? compactMoney(derived.top.total) : '—'}
              hint={
                derived?.top
                  ? `${derived.top.label} · ${percent(derived.top.share)} of spend`
                  : undefined
              }
              icon={Layers}
            />
            <SummaryTile
              label="Fastest growth"
              value={derived?.fastest ? `+${percent(derived.fastest.changePct)}` : '—'}
              hint={derived?.fastest ? derived.fastest.label : 'No movement above threshold'}
              icon={Flame}
            />
          </div>

          <Card>
            <CardHeader
              title="Spend composition"
              subtitle={`${DIMENSIONS.find((item) => item.value === dimension)?.label} by ${granularity} · stacked net cost, EUR`}
              actions={
                <Segmented
                  value={chartKind}
                  onChange={setChartKind}
                  options={[
                    { value: 'bar', label: 'Bar' },
                    { value: 'area', label: 'Area' },
                  ]}
                />
              }
            />
            <div className="px-3 pb-1 pt-3">
              <StackedSeriesChart result={result} kind={chartKind} height={300} />
            </div>
            <div className="border-t border-line px-4 py-2.5">
              <SeriesLegend
                items={result.groups.slice(0, 8).map((group, index) => ({
                  label: group.label,
                  color: CHART_COLORS[index % CHART_COLORS.length],
                  value: compactMoney(group.total),
                  share: group.share,
                }))}
              />
            </div>
          </Card>

          <Card>
            <CardHeader
              title="Spend heatmap"
              subtitle={`${DIMENSIONS.find((item) => item.value === dimension)?.label} by ${granularity} · colour intensity relative to the largest cell`}
              actions={<Badge tone="slate">{result.groups.length} rows</Badge>}
            />
            <div className="overflow-x-auto px-3 pb-4 pt-3">
              <table className="w-full min-w-[760px] border-separate border-spacing-[3px]">
                <thead>
                  <tr>
                    <th className="sticky left-0 z-10 bg-white px-2 py-1 text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                      {DIMENSIONS.find((item) => item.value === dimension)?.label}
                    </th>
                    {result.periods.map((period) => (
                      <th
                        key={period}
                        className="px-1 py-1 text-center text-[9.5px] font-medium text-muted"
                        title={periodLabel(period, granularity)}
                      >
                        {compactPeriod(period)}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {result.groups.map((group) => (
                    <tr key={group.key}>
                      <td className="sticky left-0 z-10 max-w-[210px] truncate bg-white px-2 py-1 text-[11.5px] text-slate-700">
                        {group.label}
                      </td>
                      {group.points.map((point) => {
                        const intensity = Math.min(1, point.cost / (derived?.maxCell ?? 1));
                        const alpha = point.cost <= 0 ? 0 : 0.08 + intensity * 0.82;
                        return (
                          <td key={point.period} className="p-0">
                            <div
                              className="num flex h-8 items-center justify-center rounded-[3px] text-[10px] font-medium"
                              style={{
                                background:
                                  point.cost <= 0 ? '#f8fafc' : `rgba(37, 99, 235, ${alpha.toFixed(3)})`,
                                color: alpha > 0.55 ? '#ffffff' : '#334155',
                              }}
                              title={`${group.label} · ${periodLabel(point.period, granularity)} · ${money(point.cost)}`}
                            >
                              {point.cost > 0 ? compactMoney(point.cost) : '—'}
                            </div>
                          </td>
                        );
                      })}
                    </tr>
                  ))}
                </tbody>
              </table>
              <div className="mt-3 flex items-center justify-end gap-2 text-[10px] text-muted">
                <span>Lower</span>
                <div className="flex overflow-hidden rounded-sm">
                  {[0.12, 0.28, 0.45, 0.62, 0.8, 0.95].map((alpha) => (
                    <span
                      key={alpha}
                      className="h-3 w-6"
                      style={{ background: `rgba(37, 99, 235, ${alpha})` }}
                    />
                  ))}
                </div>
                <span>Higher</span>
              </div>
            </div>
          </Card>

          <div className="grid gap-4 xl:grid-cols-3">
            <Card className="xl:col-span-2">
              <CardHeader
                title="Movers"
                subtitle={`Latest ${granularity} versus the previous one · ${rangeLabel(filter.from, filter.to)}`}
                actions={<Badge tone="slate">{periodLabel(result.periods[result.periods.length - 1] ?? '', granularity)}</Badge>}
              />
              <div className="overflow-x-auto px-1 pb-2">
                <table className="w-full min-w-[680px] border-collapse">
                  <thead>
                    <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                      <th className="px-3 py-2">Group</th>
                      <th className="px-3 py-2 text-right">Total</th>
                      <th className="px-3 py-2 text-right">Latest</th>
                      <th className="px-3 py-2 text-right">Previous</th>
                      <th className="px-3 py-2 text-right">Change</th>
                      <th className="px-3 py-2 text-right">Share</th>
                      <th className="px-3 py-2">Trend</th>
                    </tr>
                  </thead>
                  <tbody>
                    {result.groups.map((group) => {
                      const latest = group.points[group.points.length - 1]?.cost ?? 0;
                      const previous = group.points[group.points.length - 2]?.cost ?? 0;
                      const change = previous > 0 ? ((latest - previous) / previous) * 100 : latest > 0 ? 100 : 0;
                      return (
                        <tr key={group.key} className="border-t border-line/70 hover:bg-slate-50/60">
                          <td className="max-w-[220px] px-3 py-2">
                            <div className="truncate text-[12px] font-medium text-ink">{group.label}</div>
                            <div className="text-[10px] text-faint">{group.key}</div>
                          </td>
                          <td className="num px-3 py-2 text-right text-[12px] text-ink">{money(group.total)}</td>
                          <td className="num px-3 py-2 text-right text-[11.5px] text-slate-600">{money(latest)}</td>
                          <td className="num px-3 py-2 text-right text-[11.5px] text-muted">{money(previous)}</td>
                          <td className="px-3 py-2 text-right">
                            <Delta value={change} suffix="" />
                          </td>
                          <td className="num px-3 py-2 text-right text-[11px] text-muted">{percent(group.share)}</td>
                          <td className="px-3 py-2">
                            <div className="flex justify-end">
                              <Sparkline values={group.points.map((point) => point.cost)} />
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </Card>

            <Card>
              <CardHeader title="Concentration" subtitle="How much of the bill each group represents" />
              <div className="space-y-2.5 p-4">
                {result.groups.slice(0, 8).map((group, index) => (
                  <div key={group.key}>
                    <div className="mb-1 flex items-center justify-between gap-2 text-[11.5px]">
                      <span className="flex min-w-0 items-center gap-1.5">
                        <span
                          className="h-2 w-2 shrink-0 rounded-[2px]"
                          style={{ background: CHART_COLORS[index % CHART_COLORS.length] }}
                        />
                        <span className="truncate text-slate-600">{group.label}</span>
                      </span>
                      <span className="num shrink-0 font-medium text-ink">{percent(group.share)}</span>
                    </div>
                    <div className="h-1.5 overflow-hidden rounded-full bg-slate-100">
                      <div
                        className="h-full rounded-full"
                        style={{
                          width: `${Math.max(1.5, group.share)}%`,
                          background: CHART_COLORS[index % CHART_COLORS.length],
                        }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            </Card>
          </div>

          <Card>
            <CardHeader
              title="Small multiples"
              subtitle={`Shape of each ${granularity} series, top ${Math.min(6, result.groups.length)} groups`}
            />
            <div className="grid gap-3 p-4 sm:grid-cols-2 xl:grid-cols-3">
              {result.groups.slice(0, 6).map((group, index) => (
                <MiniSeries key={group.key} group={group} color={CHART_COLORS[index % CHART_COLORS.length]} />
              ))}
            </div>
          </Card>
        </>
      )}
    </div>
  );
}

function SummaryTile({
  label,
  value,
  hint,
  icon: Icon,
  delta,
}: {
  label: string;
  value: string;
  hint?: string;
  icon: typeof CalendarRange;
  delta?: number;
}) {
  return (
    <div className="panel p-4">
      <div className="flex items-center justify-between">
        <span className="text-[10px] font-semibold uppercase tracking-[0.1em] text-muted">{label}</span>
        <Icon className="h-4 w-4 text-slate-400" strokeWidth={1.8} />
      </div>
      <div className="num mt-2 text-[20px] font-semibold tracking-tight text-ink">{value}</div>
      <div className="mt-1.5 flex flex-wrap items-center gap-2">
        {delta !== undefined ? <Delta value={delta} suffix="" /> : null}
        {hint ? <span className="text-[10.5px] text-muted">{hint}</span> : null}
      </div>
    </div>
  );
}

function MiniSeries({ group, color }: { group: SeriesGroup; color: string }) {
  return (
    <div className="rounded-lg border border-line bg-white p-3">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <div className="truncate text-[11.5px] font-medium text-ink">{group.label}</div>
          <div className="text-[10px] text-muted">{percent(group.share)} of spend</div>
        </div>
        <Delta value={group.changePct} suffix="" />
      </div>
      <div className="mt-2">
        <MiniArea values={group.points.map((point) => point.cost)} color={color} />
      </div>
      <div className="mt-1 flex items-center justify-between text-[10px] text-muted">
        <span>{group.points.length} periods</span>
        <span className="num font-medium text-ink">{compactMoney(group.total)}</span>
      </div>
    </div>
  );
}
