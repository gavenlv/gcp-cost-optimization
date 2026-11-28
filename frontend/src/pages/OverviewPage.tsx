import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { format, parseISO } from 'date-fns';
import {
  AlertTriangle,
  ArrowRight,
  BadgePercent,
  CalendarClock,
  Download,
  Lightbulb,
  PiggyBank,
  Wallet,
} from 'lucide-react';
import { useBudgets, useOverview, useRecommendations, exportUrl } from '../lib/api';
import { useFilters } from '../lib/filters';
import { compactMoney, environmentLabel, money, percent, rangeLabel, shortDate } from '../lib/format';
import type { MonthlyPoint, Slice } from '../lib/types';
import {
  Badge,
  Card,
  CardHeader,
  Delta,
  EmptyState,
  KpiCard,
  LoadingPanel,
  PageHeader,
  Progress,
  Segmented,
  buttonClass,
  statusTone,
} from '../components/ui';
import { CHART_COLORS, DonutChart, TrendBarChart } from '../components/charts';

export default function OverviewPage() {
  const { filter, meta } = useFilters();
  const overview = useOverview(filter);
  const budgets = useBudgets();
  const recommendations = useRecommendations(new URLSearchParams({ status: 'open', sort: 'savings' }));
  const [trendView, setTrendView] = useState<'daily' | 'monthly'>('daily');

  const data = overview.data;
  const summary = recommendations.data?.summary;

  const budgetMap = useMemo(() => {
    const map = new Map<string, { budget: number; actual: number; forecast: number; utilizationPct: number; status: string }>();
    budgets.data?.items.forEach((item) => map.set(item.projectId, item));
    return map;
  }, [budgets.data]);

  if (overview.isLoading && !data) {
    return (
      <div className="space-y-4">
        <PageHeader title="FinOps overview" description="Cost, efficiency and savings across every GCP project." />
        <LoadingPanel label="Aggregating billing lines" height={480} />
      </div>
    );
  }

  if (!data) {
    return (
      <div className="space-y-4">
        <PageHeader title="FinOps overview" description="Cost, efficiency and savings across every GCP project." />
        <Card>
          <EmptyState
            icon={AlertTriangle}
            title="Could not load the overview"
            description="Check that the API is running and retry the query."
          />
        </Card>
      </div>
    );
  }

  const { kpis } = data;
  const peak = data.trend.reduce((max, point) => (point.cost > max.cost ? point : max), data.trend[0]);
  const annualised = kpis.savingsPotential * 12;
  const commitmentGap = Math.max(0, 60 - kpis.committedCoveragePct);

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Monitor"
        title="FinOps overview"
        description={`${rangeLabel(filter.from, filter.to)} · ${meta.lineItems.toLocaleString('en-GB')} billing lines across ${meta.projects.length} projects and ${meta.environments.length} environments. Amounts net of credits, in EUR.`}
        actions={
          <>
            <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-white px-2.5 py-1.5 text-[11px] text-slate-600">
              <span className="h-1.5 w-1.5 rounded-full bg-blue-500" />
              Primary eu-west2 · DR eu-west1
            </span>
            <a href={exportUrl(filter)} className={buttonClass('secondary')} download>
              <Download className="h-3.5 w-3.5" />
              Export CSV
            </a>
            <Link to="/recommendations" className={buttonClass('primary')}>
              Optimise spend
              <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          </>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <KpiCard
          label="Net spend"
          value={money(kpis.totalCost)}
          icon={Wallet}
          accent="blue"
          delta={kpis.changePct}
          deltaSuffix={`vs previous ${kpis.days}d`}
        />
        <KpiCard
          label="Month-end projection"
          value={money(kpis.projectedMonthEnd)}
          icon={CalendarClock}
          accent={kpis.budgetUtilizationPct > 100 ? 'amber' : 'green'}
          footer={
            <>
              <span className="text-[11.5px] text-muted">
                vs {compactMoney(kpis.scopedMonthlyBudget)} budget
              </span>
              <Badge tone={kpis.budgetUtilizationPct > 100 ? 'red' : kpis.budgetUtilizationPct > 92 ? 'amber' : 'green'}>
                {percent(kpis.budgetUtilizationPct)} used
              </Badge>
            </>
          }
        />
        <KpiCard
          label="Savings pipeline"
          value={money(kpis.savingsPotential)}
          icon={PiggyBank}
          accent="green"
          footer={
            <span className="text-[11.5px] text-muted">
              {money(annualised)} annualised · {kpis.openRecommendations} open · {kpis.idleResources} idle resources
            </span>
          }
        />
        <KpiCard
          label="Committed-use coverage"
          value={percent(kpis.committedCoveragePct)}
          icon={BadgePercent}
          accent="violet"
          footer={
            <div className="w-full">
              <div className="flex items-center justify-between text-[11px] text-muted">
                <span>Target 60% · gap {percent(commitmentGap)}</span>
                <span className="num font-medium text-slate-600">
                  {money(summary?.openMonthlySavings ?? kpis.savingsPotential)}
                </span>
              </div>
              <Progress value={kpis.committedCoveragePct} tone="violet" className="mt-1.5" />
            </div>
          }
        />
      </div>

      <div className="grid gap-4 xl:grid-cols-3">
        <Card className="xl:col-span-2">
          <CardHeader
            title="Net cost trend"
            subtitle={`${rangeLabel(filter.from, filter.to)} · daily cost net of credits, EUR`}
            actions={
              <Segmented
                value={trendView}
                onChange={setTrendView}
                options={[
                  { value: 'daily', label: 'Daily' },
                  { value: 'monthly', label: 'Monthly' },
                ]}
              />
            }
          />
          <div className="px-2 pb-1 pt-3">
            {trendView === 'daily' ? (
              <TrendBarChart data={data.trend} />
            ) : (
              <MonthlyBars data={data.monthlyTrend} />
            )}
          </div>
          <div className="grid grid-cols-3 divide-x divide-line border-t border-line">
            <FooterStat label="Period spend" value={money(kpis.totalCost)} />
            <FooterStat label="Average per day" value={money(kpis.avgDaily)} />
            <FooterStat
              label="Peak day"
              value={peak ? `${money(peak.cost)}` : '—'}
              hint={peak ? shortDate(peak.date) : undefined}
            />
          </div>
        </Card>

        <Card className="flex flex-col">
          <CardHeader
            title="Savings pipeline"
            subtitle="Open opportunities, monthly run-rate impact"
            actions={
              <span className="rounded-md bg-emerald-50 px-2 py-1 text-[10.5px] font-semibold text-emerald-700">
                {summary ? `${summary.openCount} open` : `${kpis.openRecommendations} open`}
              </span>
            }
          />
          <div className="px-4 pt-4">
            <div className="num text-[30px] font-semibold leading-none tracking-[-0.02em] text-ink">
              {money(summary?.openMonthlySavings ?? kpis.savingsPotential)}
              <span className="ml-1 text-[12px] font-normal text-muted">/ month</span>
            </div>
            <div className="mt-1 text-[11.5px] text-muted">
              {money((summary?.openMonthlySavings ?? kpis.savingsPotential) * 12)} annualised upside
            </div>
          </div>
          <div className="mt-4 flex-1 space-y-3 px-4">
            {(summary?.byCategory ?? []).slice(0, 5).map((category) => {
              const max = summary?.byCategory[0]?.monthlySavings || 1;
              return (
                <div key={category.category}>
                  <div className="mb-1 flex items-center justify-between text-[11.5px]">
                    <span className="text-slate-600">{category.category}</span>
                    <span className="num font-medium text-ink">{money(category.monthlySavings)}</span>
                  </div>
                  <Progress value={(category.monthlySavings / max) * 100} tone="green" />
                </div>
              );
            })}
          </div>
          <div className="p-4">
            <Link to="/recommendations" className={buttonClass('secondary', 'sm', 'w-full')}>
              <Lightbulb className="h-3.5 w-3.5" />
              Review all opportunities
            </Link>
          </div>
        </Card>
      </div>

      <div className="grid gap-4 xl:grid-cols-3">
        <Card className="xl:col-span-2">
          <CardHeader
            title="Cost by service"
            subtitle="Share of net spend and change against the previous period"
            actions={<span className="text-[10.5px] text-muted">Top {data.byService.length}</span>}
          />
          <div className="px-4 pb-3 pt-2">
            <div className="flex items-center gap-3 border-b border-line pb-1.5 text-[9.5px] font-semibold uppercase tracking-[0.08em] text-faint">
              <div className="w-[150px]">Service</div>
              <div className="flex-1">Relative spend</div>
              <div className="w-[78px] text-right">Net cost</div>
              <div className="w-[46px] text-right">Share</div>
              <div className="w-[84px] text-right">Change</div>
            </div>
            {data.byService.map((slice) => (
              <SliceRow key={slice.key} slice={slice} max={data.byService[0]?.cost ?? 1} />
            ))}
          </div>
        </Card>

        <Card>
          <CardHeader title="Environment mix" subtitle="Where the money is consumed" />
          <div className="px-4 pt-3">
            <DonutChart
              data={data.byEnvironment.map((slice, index) => ({
                label: environmentLabel(slice.label),
                value: slice.cost,
                color: CHART_COLORS[index % CHART_COLORS.length],
              }))}
              total={compactMoney(kpis.totalCost)}
              centerLabel="Net spend"
              height={176}
            />
            <div className="mt-2 space-y-2">
              {data.byEnvironment.map((slice, index) => (
                <div key={slice.key} className="flex items-center gap-2 text-[11.5px]">
                  <span
                    className="h-2 w-2 rounded-[2px]"
                    style={{ background: CHART_COLORS[index % CHART_COLORS.length] }}
                  />
                  <span className="flex-1 text-slate-600">{environmentLabel(slice.label)}</span>
                  <span className="num text-slate-500">{percent(slice.share)}</span>
                  <span className="num w-[62px] text-right font-medium text-ink">{compactMoney(slice.cost)}</span>
                </div>
              ))}
            </div>
          </div>
          <div className="mt-3 border-t border-line px-4 py-3">
            <div className="mb-2 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-faint">
              Deployment footprint
            </div>
            <div className="flex h-2 overflow-hidden rounded-full bg-slate-100">
              {data.byRegion.map((slice, index) => (
                <div
                  key={slice.key}
                  style={{
                    width: `${slice.share}%`,
                    background: index === 0 ? '#2563eb' : index === 1 ? '#0d9488' : '#cbd5e1',
                  }}
                  title={`${slice.label} · ${percent(slice.share)}`}
                />
              ))}
            </div>
            <div className="mt-2 space-y-1">
              {data.byRegion.slice(0, 3).map((slice, index) => (
                <div key={slice.key} className="flex items-center justify-between text-[11px]">
                  <span className="flex items-center gap-1.5 text-slate-600">
                    <span
                      className="h-1.5 w-1.5 rounded-full"
                      style={{ background: index === 0 ? '#2563eb' : index === 1 ? '#0d9488' : '#cbd5e1' }}
                    />
                    {slice.label}
                  </span>
                  <span className="num text-slate-500">{percent(slice.share)}</span>
                </div>
              ))}
            </div>
          </div>
        </Card>
      </div>

      <div className="grid gap-4 xl:grid-cols-3">
        <Card className="xl:col-span-2">
          <CardHeader
            title="Projects"
            subtitle="Spend, movement and budget burn for the current month"
            actions={
              <Link to="/explorer" className="text-[11px] font-medium text-brand hover:underline">
                Explore by project
              </Link>
            }
          />
          <div className="overflow-x-auto px-1 pb-2 pt-1">
            <table className="w-full min-w-[560px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.08em] text-faint">
                  <th className="px-3 py-2">Project</th>
                  <th className="px-3 py-2">Environment</th>
                  <th className="px-3 py-2 text-right">Net cost</th>
                  <th className="px-3 py-2 text-right">Share</th>
                  <th className="px-3 py-2 text-right">Change</th>
                  <th className="px-3 py-2">Budget</th>
                </tr>
              </thead>
              <tbody>
                {data.byProject.map((slice) => {
                  const budget = budgetMap.get(slice.key);
                  return (
                    <tr key={slice.key} className="border-t border-line/80 hover:bg-slate-50/60">
                      <td className="px-3 py-2">
                        <div className="text-[12px] font-medium text-ink">{slice.label}</div>
                        <div className="text-[10px] text-faint">{slice.key}</div>
                      </td>
                      <td className="px-3 py-2">
                        <Badge tone={statusTone(meta.projects.find((project) => project.id === slice.key)?.environment ?? '')}>
                          {environmentLabel(meta.projects.find((project) => project.id === slice.key)?.environment ?? '')}
                        </Badge>
                      </td>
                      <td className="num px-3 py-2 text-right text-[12px] text-ink">{money(slice.cost)}</td>
                      <td className="num px-3 py-2 text-right text-[11.5px] text-muted">{percent(slice.share)}</td>
                      <td className="px-3 py-2 text-right">
                        <Delta value={slice.changePct} suffix="" />
                      </td>
                      <td className="px-3 py-2">
                        {budget ? (
                          <div className="w-[132px]">
                            <div className="mb-1 flex items-center justify-between text-[10px] text-muted">
                              <span>{percent(budget.utilizationPct)}</span>
                              <Badge tone={statusTone(budget.status)}>{budget.status}</Badge>
                            </div>
                            <Progress
                              value={budget.utilizationPct}
                              tone={budget.status === 'over' ? 'red' : budget.status === 'at-risk' ? 'amber' : 'green'}
                            />
                          </div>
                        ) : (
                          <span className="text-[11px] text-faint">—</span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </Card>

        <Card className="flex flex-col">
          <CardHeader
            title="Recent anomalies"
            subtitle="Daily deviations above the trailing median"
            actions={
              <Link to="/governance" className="text-[11px] font-medium text-brand hover:underline">
                All
              </Link>
            }
          />
          <div className="flex-1 divide-y divide-line px-4">
            {data.anomalies.length === 0 ? (
              <EmptyState title="No anomalies detected" description="Spend is within the expected band for this period." />
            ) : (
              data.anomalies.map((anomaly) => (
                <div key={anomaly.id} className="flex items-start gap-2.5 py-2.5">
                  <span
                    className={`mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full ${
                      anomaly.severity === 'high'
                        ? 'bg-rose-500'
                        : anomaly.severity === 'medium'
                          ? 'bg-amber-500'
                          : 'bg-slate-400'
                    }`}
                  />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="truncate text-[12px] font-medium text-ink">{anomaly.service}</span>
                      <span className="num shrink-0 text-[11px] font-semibold text-rose-600">
                        +{money(anomaly.delta)}
                      </span>
                    </div>
                    <div className="mt-0.5 truncate text-[10.5px] text-muted">
                      {shortDate(anomaly.date)} · {anomaly.projectName}
                    </div>
                    <div className="mt-0.5 line-clamp-1 text-[10.5px] text-faint">{anomaly.likelyCause}</div>
                  </div>
                </div>
              ))
            )}
          </div>
          <div className="border-t border-line p-3">
            <Link to="/governance" className={buttonClass('secondary', 'sm', 'w-full')}>
              <AlertTriangle className="h-3.5 w-3.5" />
              Investigate anomalies
            </Link>
          </div>
        </Card>
      </div>

      <Card>
        <CardHeader
          title="Top opportunities"
          subtitle="Highest impact actions, ranked by monthly savings"
          actions={
            <Link to="/recommendations" className="text-[11px] font-medium text-brand hover:underline">
              View all {kpis.openRecommendations}
            </Link>
          }
        />
        <div className="grid gap-2 p-4 sm:grid-cols-2 xl:grid-cols-3">
          {data.recommendations.map((recommendation) => (
            <Link
              key={recommendation.id}
              to="/recommendations"
              className="group rounded-lg border border-line bg-white p-3 transition-shadow hover:shadow-[0_8px_20px_-14px_rgba(15,23,42,0.3)]"
            >
              <div className="flex items-center justify-between gap-2">
                <Badge tone="blue">{recommendation.category}</Badge>
                <span className="num text-[12px] font-semibold text-emerald-600">
                  {money(recommendation.monthlySavings)}/mo
                </span>
              </div>
              <div className="mt-2 line-clamp-2 text-[12px] font-medium leading-snug text-ink group-hover:text-brand">
                {recommendation.title}
              </div>
              <div className="mt-1.5 flex items-center justify-between text-[10.5px] text-muted">
                <span className="truncate">{recommendation.projectName}</span>
                <span className="shrink-0">{Math.round(recommendation.confidence * 100)}% confidence</span>
              </div>
            </Link>
          ))}
        </div>
      </Card>
    </div>
  );
}

function FooterStat({ label, value, hint }: { label: string; value: string; hint?: string }) {
  return (
    <div className="px-4 py-3">
      <div className="text-[9.5px] font-semibold uppercase tracking-[0.09em] text-faint">{label}</div>
      <div className="num mt-0.5 text-[14px] font-semibold text-ink">{value}</div>
      {hint ? <div className="text-[10px] text-muted">{hint}</div> : null}
    </div>
  );
}

function SliceRow({ slice, max }: { slice: Slice; max: number }) {
  return (
    <div className="flex items-center gap-3 border-b border-line/60 py-2 last:border-0">
      <div className="w-[150px] truncate text-[12px] text-slate-700">{slice.label}</div>
      <div className="flex-1">
        <div className="h-1.5 overflow-hidden rounded-full bg-slate-100">
          <div
            className="h-full rounded-full bg-blue-500"
            style={{ width: `${Math.max(2, (slice.cost / max) * 100)}%` }}
          />
        </div>
      </div>
      <div className="num w-[78px] text-right text-[11.5px] font-medium text-ink">{money(slice.cost)}</div>
      <div className="num w-[46px] text-right text-[11px] text-muted">{percent(slice.share, 1)}</div>
      <div className="w-[84px] text-right">
        <Delta value={slice.changePct} suffix="" />
      </div>
    </div>
  );
}

function MonthlyBars({ data }: { data: MonthlyPoint[] }) {
  const max = Math.max(...data.map((item) => item.cost), 1);
  return (
    <div className="flex h-[268px] items-end gap-2 px-2 pb-1 pt-4">
      {data.map((item) => (
        <div
          key={item.period}
          className="group flex h-full flex-1 flex-col items-center justify-end gap-1"
          title={`${format(parseISO(`${item.period}-01`), 'MMMM yyyy')} · ${money(item.cost)}`}
        >
          <span className="num text-[9px] text-slate-500 opacity-0 transition-opacity group-hover:opacity-100">
            {compactMoney(item.cost)}
          </span>
          <div
            className="w-full rounded-t-[3px] bg-blue-500/85 transition-colors group-hover:bg-blue-600"
            style={{ height: `${Math.max(3, (item.cost / max) * 205)}px` }}
          />
          <span className="text-[9.5px] text-slate-500">{format(parseISO(`${item.period}-01`), 'MMM')}</span>
        </div>
      ))}
    </div>
  );
}
