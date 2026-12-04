import { useMemo, useState } from 'react';
import { differenceInCalendarDays, parseISO } from 'date-fns';
import {
  BarChart3,
  ChevronRight,
  Download,
  Filter,
  Layers,
  LineChart as LineChartIcon,
  RotateCcw,
  Table2,
  X,
} from 'lucide-react';
import { exportUrl, useRecords, useSeries, useTable } from '../lib/api';
import type { ExtraParams } from '../lib/api';
import { useFilters } from '../lib/filters';
import {
  environmentLabel,
  humanize,
  modelLabel,
  money,
  number,
  percent,
  rangeLabel,
  regionLabel,
  shortDate,
} from '../lib/format';
import type { CostRecord, FilterState, TableRow } from '../lib/types';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  Delta,
  EmptyState,
  LoadingPanel,
  PageHeader,
  Segmented,
  Spinner,
  buttonClass,
} from '../components/ui';
import { MultiSelect, Select } from '../components/Select';
import { CHART_COLORS, Sparkline, StackedSeriesChart } from '../components/charts';

const DIMENSIONS = [
  { key: 'project', label: 'Project' },
  { key: 'environment', label: 'Environment' },
  { key: 'service', label: 'Service' },
  { key: 'usecase', label: 'Use case' },
  { key: 'sku', label: 'SKU' },
  { key: 'region', label: 'Region' },
  { key: 'zone', label: 'Zone' },
  { key: 'pricingModel', label: 'Pricing model' },
] as const;

type DimensionKey = (typeof DIMENSIONS)[number]['key'];

interface PathStep {
  dimension: DimensionKey;
  value: string;
  label: string;
}

const API_PARAM: Record<DimensionKey, string> = {
  project: 'project',
  environment: 'env',
  service: 'service',
  usecase: 'usecase',
  sku: 'sku',
  region: 'region',
  zone: 'zone',
  pricingModel: 'pricingModel',
};

export default function ExplorerPage() {
  const { filter, meta } = useFilters();
  const [view, setView] = useState<'breakdown' | 'records'>('breakdown');
  const [groupDim, setGroupDim] = useState<DimensionKey>('service');
  const [path, setPath] = useState<PathStep[]>([]);
  const [granularity, setGranularity] = useState('month');
  const [chartKind, setChartKind] = useState<'area' | 'bar'>('bar');
  const [services, setServices] = useState<string[]>([]);
  const [usecases, setUsecases] = useState<string[]>([]);
  const [regions, setRegions] = useState<string[]>([]);
  const [zones, setZones] = useState<string[]>([]);
  const [pricingModels, setPricingModels] = useState<string[]>([]);

  const pathParams = useMemo(() => {
    const params: Record<string, string> = {};
    path.forEach((step) => {
      params[API_PARAM[step.dimension]] = step.value;
    });
    return params;
  }, [path]);

  const extra = useMemo(
    () => ({
      ...pathParams,
      service: pathParams.service ? undefined : services,
      usecase: pathParams.usecase ? undefined : usecases,
      region: pathParams.region ? undefined : regions,
      zone: pathParams.zone ? undefined : zones,
      pricingModel: pathParams.pricingModel ? undefined : pricingModels,
    }),
    [pathParams, services, usecases, regions, zones, pricingModels],
  );

  const series = useSeries(filter, extra, { groupBy: [groupDim], granularity, top: 8 });
  const table = useTable(filter, extra, groupDim, 30);

  const days = differenceInCalendarDays(parseISO(filter.to), parseISO(filter.from)) + 1;
  const nextDimension = DIMENSIONS[DIMENSIONS.findIndex((dimension) => dimension.key === groupDim) + 1];
  const activeFilterCount =
    services.length + usecases.length + regions.length + zones.length + pricingModels.length + path.length;

  const resetAll = () => {
    setPath([]);
    setGroupDim('service');
    setServices([]);
    setUsecases([]);
    setRegions([]);
    setZones([]);
    setPricingModels([]);
  };

  const drill = (row: TableRow) => {
    if (row.key === 'Other' || !nextDimension) {
      return;
    }
    setPath((current) => [
      ...current,
      { dimension: groupDim, value: row.key, label: row.label },
    ]);
    setGroupDim(nextDimension.key);
  };

  const result = series.data;

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Monitor"
        title="Cost explorer"
        description="Build any slice of the bill, compare periods and drill from project down to the individual SKU line."
        actions={
          <>
            <Segmented
              value={view}
              onChange={setView}
              options={[
                { value: 'breakdown', label: 'Breakdown' },
                { value: 'records', label: 'Line items' },
              ]}
            />
            <a href={exportUrl(filter, extra)} className={buttonClass('secondary')} download>
              <Download className="h-3.5 w-3.5" />
              Export slice
            </a>
          </>
        }
      />

      <Card>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-3 p-4">
          <div>
            <div className="mb-1 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              Break down by
            </div>
            <Select
              value={groupDim}
              onChange={(value) => {
                setGroupDim(value as DimensionKey);
                setPath([]);
              }}
              options={DIMENSIONS.map((dimension) => ({ value: dimension.key, label: dimension.label }))}
              className="w-[150px]"
            />
          </div>
          <div>
            <div className="mb-1 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              Granularity
            </div>
            <Segmented
              value={granularity}
              onChange={setGranularity}
              options={[
                { value: 'day', label: 'Day' },
                { value: 'week', label: 'Week' },
                { value: 'month', label: 'Month' },
              ]}
            />
          </div>
          <div>
            <div className="mb-1 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              Chart
            </div>
            <Segmented
              value={chartKind}
              onChange={setChartKind}
              options={[
                { value: 'area', label: 'Area' },
                { value: 'bar', label: 'Bars' },
              ]}
            />
          </div>
          <div className="hidden h-9 w-px bg-line lg:block" />
          <div>
            <div className="mb-1 flex items-center gap-1 text-[9.5px] font-semibold uppercase tracking-[0.1em] text-muted">
              <Filter className="h-3 w-3" /> Filters
              {activeFilterCount > 0 ? (
                <span className="rounded bg-slate-100 px-1 text-[9px] text-slate-600">{activeFilterCount}</span>
              ) : null}
            </div>
            <div className="flex flex-wrap items-center gap-1.5">
              <MultiSelect
                options={meta.services.map((value) => ({ value, label: value }))}
                selected={services}
                onChange={setServices}
                placeholder="All services"
                searchable
              />
              <MultiSelect
                options={meta.usecases.map((value) => ({ value, label: humanize(value) }))}
                selected={usecases}
                onChange={setUsecases}
                placeholder="All use cases"
                searchable
              />
              <MultiSelect
                options={meta.regions.map((value) => ({ value, label: regionLabel(value) }))}
                selected={regions}
                onChange={setRegions}
                placeholder="All regions"
              />
              <MultiSelect
                options={meta.zones.map((value) => ({ value, label: value }))}
                selected={zones}
                onChange={setZones}
                placeholder="All zones"
                searchable
              />
              <MultiSelect
                options={meta.pricingModels.map((value) => ({ value, label: modelLabel(value) }))}
                selected={pricingModels}
                onChange={setPricingModels}
                placeholder="All pricing models"
              />
              {activeFilterCount > 0 ? (
                <Button variant="ghost" size="sm" onClick={resetAll}>
                  <RotateCcw className="h-3.5 w-3.5" />
                  Clear
                </Button>
              ) : null}
            </div>
          </div>
        </div>

        {path.length > 0 ? (
          <div className="flex flex-wrap items-center gap-1.5 border-t border-line bg-slate-50/60 px-4 py-2">
            <span className="text-[10px] font-semibold uppercase tracking-[0.08em] text-faint">Drill path</span>
            <button
              type="button"
              onClick={() => {
                setPath([]);
                setGroupDim(DIMENSIONS[0].key);
              }}
              className="rounded-md border border-line bg-white px-1.5 py-0.5 text-[10.5px] text-slate-600 hover:bg-slate-50"
            >
              All data
            </button>
            {path.map((step, index) => (
              <span key={`${step.dimension}-${step.value}`} className="flex items-center gap-1">
                <ChevronRight className="h-3 w-3 text-slate-300" />
                <span className="inline-flex items-center gap-1 rounded-md border border-blue-100 bg-blue-50 px-1.5 py-0.5 text-[10.5px] text-blue-700">
                  <span className="text-blue-400">{DIMENSIONS.find((d) => d.key === step.dimension)?.label}:</span>
                  <span className="max-w-[180px] truncate font-medium">{step.label}</span>
                  <button
                    type="button"
                    onClick={() => {
                      setPath(path.slice(0, index));
                      setGroupDim(step.dimension);
                    }}
                    className="rounded text-blue-400 hover:text-blue-700"
                  >
                    <X className="h-3 w-3" />
                  </button>
                </span>
              </span>
            ))}
          </div>
        ) : null}
      </Card>

      {view === 'breakdown' ? (
        <>
          <Card>
            <CardHeader
              title={`Net cost by ${DIMENSIONS.find((dimension) => dimension.key === groupDim)?.label.toLowerCase()}`}
              subtitle={`${rangeLabel(filter.from, filter.to)} · ${result?.lineCount.toLocaleString('en-GB') ?? 0} billing lines · ${days} days`}
              actions={
                result ? (
                  <div className="flex items-baseline gap-2">
                    <span className="num text-[18px] font-semibold text-ink">{money(result.grandTotal)}</span>
                    <Badge tone="slate">{result.periods.length} periods</Badge>
                  </div>
                ) : null
              }
            />
            <div className="px-2 pb-2 pt-4">
              {series.isLoading && !result ? (
                <LoadingPanel height={300} label="Aggregating cost series" />
              ) : result && result.groups.length > 0 ? (
                <StackedSeriesChart result={result} kind={chartKind} height={304} />
              ) : (
                <EmptyState
                  icon={BarChart3}
                  title="No spend for this selection"
                  description="Widen the date range or remove a filter to see cost."
                />
              )}
            </div>
            {result ? (
              <div className="flex flex-wrap gap-x-4 gap-y-1.5 border-t border-line px-4 py-2.5">
                {result.groups.map((group, index) => (
                  <button
                    key={group.key}
                    type="button"
                    onClick={() => {
                      if (!nextDimension || group.key === 'Other') {
                        return;
                      }
                      setPath((current) => [
                        ...current,
                        { dimension: groupDim, value: group.key, label: group.label },
                      ]);
                      setGroupDim(nextDimension.key);
                    }}
                    className="flex min-w-0 items-center gap-1.5 text-[11px] hover:opacity-80"
                    title={`${group.label} · ${percent(group.share)}`}
                  >
                    <span
                      className="h-2 w-2 shrink-0 rounded-[2px]"
                      style={{ background: CHART_COLORS[index % CHART_COLORS.length] }}
                    />
                    <span className="max-w-[180px] truncate text-slate-600">{group.label}</span>
                    <span className="num shrink-0 font-medium text-ink">{money(group.total)}</span>
                    <Delta value={group.changePct} suffix="" />
                  </button>
                ))}
              </div>
            ) : null}
          </Card>

          <Card>
            <CardHeader
              title="Breakdown"
              subtitle={
                nextDimension
                  ? `Click a row to drill into ${nextDimension.label.toLowerCase()}`
                  : 'Lowest level available for this dimension'
              }
              actions={
                <div className="flex items-center gap-2 text-[10.5px] text-muted">
                  <Layers className="h-3.5 w-3.5" />
                  {table.data?.length ?? 0} groups
                </div>
              }
            />
            {table.isLoading && !table.data ? (
              <div className="p-4">
                <LoadingPanel height={240} label="Building breakdown" />
              </div>
            ) : table.data && table.data.length > 0 ? (
              <div className="overflow-x-auto px-1 pb-2">
                <table className="w-full min-w-[820px] border-collapse">
                  <thead>
                    <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.08em] text-faint">
                      <th className="px-3 py-2">{DIMENSIONS.find((d) => d.key === groupDim)?.label}</th>
                      <th className="px-3 py-2 text-right">Net cost</th>
                      <th className="px-3 py-2 text-right">Share</th>
                      <th className="px-3 py-2 text-right">Prev. period</th>
                      <th className="px-3 py-2 text-right">Change</th>
                      <th className="px-3 py-2 text-right">Avg / day</th>
                      <th className="px-3 py-2 text-right">Lines</th>
                      <th className="px-3 py-2">Trend</th>
                      <th className="w-8 px-2 py-2" />
                    </tr>
                  </thead>
                  <tbody>
                    {table.data.map((row) => {
                      const clickable = row.key !== 'Other' && !!nextDimension;
                      return (
                        <tr
                          key={row.key}
                          onClick={() => clickable && drill(row)}
                          className={`border-t border-line/70 ${clickable ? 'cursor-pointer hover:bg-slate-50/70' : ''}`}
                        >
                          <td className="max-w-[280px] px-3 py-2">
                            <div className="truncate text-[12px] font-medium text-ink">{row.label}</div>
                            <div className="truncate text-[10px] text-faint">{row.key}</div>
                          </td>
                          <td className="num px-3 py-2 text-right text-[12px] text-ink">{money(row.cost)}</td>
                          <td className="num px-3 py-2 text-right text-[11.5px] text-muted">{percent(row.share)}</td>
                          <td className="num px-3 py-2 text-right text-[11.5px] text-muted">{money(row.previousCost)}</td>
                          <td className="px-3 py-2 text-right">
                            <Delta value={row.changePct} suffix="" />
                          </td>
                          <td className="num px-3 py-2 text-right text-[11.5px] text-muted">{money(row.avgDaily)}</td>
                          <td className="num px-3 py-2 text-right text-[11px] text-faint">{row.lineItems}</td>
                          <td className="px-3 py-2 text-right">
                            <div className="flex justify-end">
                              <Sparkline values={row.spark} />
                            </div>
                          </td>
                          <td className="px-2 py-2 text-right">
                            {clickable ? (
                              <ChevronRight className="h-3.5 w-3.5 text-slate-300" />
                            ) : null}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            ) : (
              <EmptyState icon={Table2} title="Nothing to break down" description="Adjust the filters to include spend." />
            )}
          </Card>
        </>
      ) : (
        <RecordsTab filter={filter} extra={extra} />
      )}
    </div>
  );
}

function RecordsTab({ filter, extra }: { filter: FilterState; extra: ExtraParams }) {
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState('cost-desc');
  const records = useRecords(filter, extra, page, 25, sort);
  const data = records.data;
  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  return (
    <Card>
      <CardHeader
        title="Billing line items"
        subtitle="Raw normalised rows behind the current slice, net of credits"
        actions={
          <div className="flex items-center gap-2">
            {records.isFetching ? <Spinner /> : null}
            <Select
              value={sort}
              onChange={(value) => {
                setSort(value);
                setPage(0);
              }}
              options={[
                { value: 'cost-desc', label: 'Highest cost' },
                { value: 'cost-asc', label: 'Lowest cost' },
                { value: 'date-desc', label: 'Newest first' },
                { value: 'date-asc', label: 'Oldest first' },
                { value: 'usage-desc', label: 'Highest usage' },
              ]}
              className="w-[140px]"
            />
            <a href={exportUrl(filter, extra)} className={buttonClass('secondary', 'sm')} download>
              <Download className="h-3.5 w-3.5" />
              CSV
            </a>
          </div>
        }
      />
      {records.isLoading && !data ? (
        <div className="p-4">
          <LoadingPanel height={320} label="Loading line items" />
        </div>
      ) : data && data.items.length > 0 ? (
        <>
          <div className="overflow-x-auto px-1 pb-1 pt-2">
            <table className="w-full min-w-[1080px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Date</th>
                  <th className="px-3 py-2">Project</th>
                  <th className="px-3 py-2">Environment</th>
                  <th className="px-3 py-2">Service / SKU</th>
                  <th className="px-3 py-2">Use case</th>
                  <th className="px-3 py-2">Region / zone</th>
                  <th className="px-3 py-2">Pricing</th>
                  <th className="px-3 py-2 text-right">Usage</th>
                  <th className="px-3 py-2 text-right">Unit price</th>
                  <th className="px-3 py-2 text-right">Credits</th>
                  <th className="px-3 py-2 text-right">Net cost</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((record: CostRecord, index) => (
                  <tr key={`${record.date}-${record.service}-${index}`} className="border-t border-line/70 hover:bg-slate-50/60">
                    <td className="num whitespace-nowrap px-3 py-2 text-[11.5px] text-slate-600">
                      {shortDate(record.date)}
                    </td>
                    <td className="px-3 py-2">
                      <div className="text-[11.5px] font-medium text-ink">{record.projectName}</div>
                      <div className="text-[10px] text-faint">{record.projectId}</div>
                    </td>
                    <td className="px-3 py-2">
                      <Badge tone="slate">{environmentLabel(record.environment)}</Badge>
                    </td>
                    <td className="max-w-[260px] px-3 py-2">
                      <div className="truncate text-[11.5px] text-ink">{record.service}</div>
                      <div className="truncate text-[10px] text-faint">{record.sku}</div>
                    </td>
                    <td className="px-3 py-2 text-[11.5px] text-slate-600">{humanize(record.usecase)}</td>
                    <td className="whitespace-nowrap px-3 py-2 text-[11px] text-slate-600">
                      {record.region}
                      {record.zone ? ` · ${record.zone}` : ' · regional'}
                    </td>
                    <td className="px-3 py-2">
                      <Badge tone="slate">{modelLabel(record.pricingModel)}</Badge>
                    </td>
                    <td className="num whitespace-nowrap px-3 py-2 text-right text-[11px] text-slate-600">
                      {number(record.usage, 1)} {record.unit}
                    </td>
                    <td className="num whitespace-nowrap px-3 py-2 text-right text-[11px] text-slate-600">
                      ${record.unitPrice.toFixed(6)}
                    </td>
                    <td className="num whitespace-nowrap px-3 py-2 text-right text-[11px] text-slate-500">
                      {record.credits > 0 ? `−${money(record.credits, true)}` : '—'}
                    </td>
                    <td className="num whitespace-nowrap px-3 py-2 text-right text-[12px] font-semibold text-ink">
                      {money(record.cost, true)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="flex flex-wrap items-center justify-between gap-3 border-t border-line px-4 py-2.5 text-[11px] text-muted">
            <span>
              Showing {page * data.size + 1}–{Math.min((page + 1) * data.size, data.total)} of{' '}
              {data.total.toLocaleString('en-GB')} lines · {money(data.totalCost)} net
            </span>
            <div className="flex items-center gap-1.5">
              <Button variant="secondary" size="xs" onClick={() => setPage((value) => Math.max(0, value - 1))} disabled={page === 0}>
                Previous
              </Button>
              <span className="px-1 text-[11px]">
                Page {page + 1} / {totalPages}
              </span>
              <Button
                variant="secondary"
                size="xs"
                onClick={() => setPage((value) => Math.min(totalPages - 1, value + 1))}
                disabled={page >= totalPages - 1}
              >
                Next
              </Button>
            </div>
          </div>
        </>
      ) : (
        <EmptyState
          icon={LineChartIcon}
          title="No line items match"
          description="Remove a filter or widen the date range to see raw billing rows."
        />
      )}
    </Card>
  );
}
