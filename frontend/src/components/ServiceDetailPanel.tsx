import { useMemo, useState } from 'react';
import { ChevronRight, Filter, Layers, X } from 'lucide-react';
import { buildParams, useResourceFootprintDetails } from '../lib/api';
import { useFilters } from '../lib/filters';
import { environmentLabel, formatStorage, humanize, money, number, percent } from '../lib/format';
import type { ResourceDetail } from '../lib/types';
import { Badge, Button, Card, CardHeader, EmptyState, LoadingPanel, statusTone } from './ui';
import { SearchInput, Select } from './Select';
import { Drawer } from './Drawer';

const SORT_OPTIONS = [
  { value: 'size', label: 'Sort: size' },
  { value: 'cost', label: 'Sort: cost' },
  { value: 'name', label: 'Sort: name' },
  { value: 'project', label: 'Sort: project' },
];

function configuration(resource: ResourceDetail): string {
  if (resource.resourceType === 'VM' || resource.resourceType === 'CLOUD_SQL') {
    const parts = [resource.machineType];
    if (resource.vCpu !== null) {
      parts.push(`${number(resource.vCpu, 0)} vCPU`);
    }
    if (resource.memoryGb !== null) {
      parts.push(`${number(resource.memoryGb, 0)} GB`);
    }
    return parts.filter(Boolean).join(' · ');
  }
  if (resource.resourceType === 'LOGGING_BUCKET') {
    return `${resource.retentionDays ?? '—'}-day retention`;
  }
  return resource.machineType || humanize(resource.resourceType);
}

function sizeLabel(resource: ResourceDetail): string {
  if (resource.sizeGb !== null) {
    return formatStorage(resource.sizeGb);
  }
  if (resource.dailyIngestGb !== null) {
    return `${number(resource.dailyIngestGb, 1)} GB/day`;
  }
  return '—';
}

export function ServiceDetailPanel({
  service,
  projectId,
  onClose,
}: {
  service: string;
  projectId?: string;
  onClose: () => void;
}) {
  const { filter } = useFilters();
  const [name, setName] = useState('');
  const [label, setLabel] = useState('all');
  const [sort, setSort] = useState('size');
  const [direction, setDirection] = useState('desc');
  const [minCost, setMinCost] = useState('');
  const [maxCost, setMaxCost] = useState('');
  const [selected, setSelected] = useState<ResourceDetail | null>(null);

  const params = buildParams(filter);
  params.set('service', service);
  if (projectId) {
    params.set('project', projectId);
  }
  if (name.trim()) {
    params.set('name', name.trim());
  }
  if (label !== 'all') {
    params.append('label', label);
  }
  if (minCost.trim()) {
    params.set('minCost', minCost.trim());
  }
  if (maxCost.trim()) {
    params.set('maxCost', maxCost.trim());
  }
  params.set('sort', sort);
  params.set('direction', direction);

  const query = useResourceFootprintDetails(params);
  const data = query.data;
  const items = data?.items ?? [];

  const labelOptions = useMemo(() => {
    const options = [{ value: 'all', label: 'All labels' }];
    for (const [key, values] of Object.entries(data?.labels ?? {})) {
      for (const value of values) {
        options.push({ value: `${key}=${value}`, label: `${key}=${value}` });
      }
    }
    return options;
  }, [data]);

  const reset = () => {
    setName('');
    setLabel('all');
    setSort('size');
    setDirection('desc');
    setMinCost('');
    setMaxCost('');
  };

  return (
    <Card>
      <CardHeader
        title={`${service} details${projectId ? ' · project drill-down' : ''}`}
        subtitle={`${number(data?.summary.resources ?? 0)} resources · ${
          (data?.summary.sizeGb ?? 0) > 0
            ? formatStorage(data?.summary.sizeGb ?? 0)
            : `${number(data?.summary.vCpu ?? 0, 1)} vCPU`
        } · ${money(data?.summary.monthlyCost ?? 0)}/mo`}
        actions={
          <div className="flex items-center gap-2">
            <Badge tone="slate">{data?.summary.vCpu ? `${number(data.summary.vCpu, 1)} vCPU` : 'No vCPU'}</Badge>
            <Button variant="ghost" size="sm" onClick={onClose} aria-label="Close details">
              <X className="h-3.5 w-3.5" />
            </Button>
          </div>
        }
      />

      <div className="flex flex-wrap items-center gap-2 border-b border-line px-4 py-2.5">
        <SearchInput
          value={name}
          onChange={setName}
          placeholder="Name wildcard e.g. checkout-*"
          className="w-[240px]"
        />
        <Select value={label} onChange={setLabel} options={labelOptions} className="w-[190px]" />
        <Select value={sort} onChange={setSort} options={SORT_OPTIONS} className="w-[140px]" />
        <Select
          value={direction}
          onChange={setDirection}
          options={[
            { value: 'desc', label: 'Descending' },
            { value: 'asc', label: 'Ascending' },
          ]}
          className="w-[132px]"
        />
        <input
          value={minCost}
          onChange={(event) => setMinCost(event.target.value)}
          inputMode="decimal"
          placeholder="Min $/mo"
          className="focus-ring h-8 w-[92px] rounded-lg border border-line bg-panel px-2 text-[12px] placeholder:text-faint"
        />
        <input
          value={maxCost}
          onChange={(event) => setMaxCost(event.target.value)}
          inputMode="decimal"
          placeholder="Max $/mo"
          className="focus-ring h-8 w-[92px] rounded-lg border border-line bg-panel px-2 text-[12px] placeholder:text-faint"
        />
        <Button variant="ghost" size="sm" onClick={reset}>
          <Filter className="mr-1 h-3.5 w-3.5" /> Reset
        </Button>
      </div>

      {query.isLoading && !data ? (
        <LoadingPanel label="Loading resource details" height={220} />
      ) : items.length === 0 ? (
        <EmptyState
          icon={Layers}
          title="No matching resources"
          description="Try a broader name wildcard, clear the label filter, or widen the cost range."
        />
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[980px] border-collapse">
            <thead>
              <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                <th className="px-4 py-2">Resource</th>
                <th className="px-3 py-2">Project</th>
                <th className="px-3 py-2">Location</th>
                <th className="px-3 py-2">Configuration</th>
                <th className="px-3 py-2 text-right">Size</th>
                <th className="px-3 py-2 text-right">Cost / mo</th>
                <th className="px-3 py-2">Labels</th>
                <th className="px-2 py-2" />
              </tr>
            </thead>
            <tbody>
              {items.map((resource) => {
                const labels = Object.entries(resource.labels);
                return (
                  <tr
                    key={resource.id}
                    onClick={() => setSelected(resource)}
                    className="cursor-pointer border-t border-line/70 hover:bg-slate-50/70"
                  >
                    <td className="px-4 py-2.5">
                      <div className="text-[12px] font-medium text-ink">{resource.name}</div>
                      <div className="mt-0.5 flex items-center gap-1.5">
                        <span className="text-[10px] text-faint">{humanize(resource.resourceType)}</span>
                        <Badge tone={statusTone(resource.status)}>{humanize(resource.status)}</Badge>
                      </div>
                    </td>
                    <td className="max-w-[170px] px-3 py-2.5">
                      <div className="truncate text-[11.5px] text-ink">{resource.projectName}</div>
                      <div className="text-[10px] text-faint">{environmentLabel(resource.environment)}</div>
                    </td>
                    <td className="px-3 py-2.5 text-[11px] text-slate-600">
                      <div>{resource.region || '—'}</div>
                      <div className="text-[10px] text-faint">{resource.zone || 'global'}</div>
                    </td>
                    <td className="max-w-[220px] px-3 py-2.5 text-[11px] text-slate-600">
                      <div className="truncate">{configuration(resource)}</div>
                      {resource.accessPct !== null ? (
                        <div className="text-[10px] text-faint">{percent(resource.accessPct, 0)} accessed</div>
                      ) : null}
                    </td>
                    <td className="num px-3 py-2.5 text-right text-[11.5px] text-ink">
                      <div>{sizeLabel(resource)}</div>
                      {resource.dailyIngestGb !== null && resource.sizeGb !== null ? (
                        <div className="text-[10px] text-faint">{number(resource.dailyIngestGb, 1)} GB/day</div>
                      ) : null}
                    </td>
                    <td className="num px-3 py-2.5 text-right">
                      <div className="text-[11.5px] font-medium text-ink">{money(resource.monthlyCost)}</div>
                      {resource.potentialSavings > 0 ? (
                        <div className="text-[10px] text-emerald-600">
                          save {money(resource.potentialSavings)}
                        </div>
                      ) : null}
                    </td>
                    <td className="px-3 py-2.5">
                      <div className="flex max-w-[190px] flex-wrap gap-1">
                        {labels.slice(0, 3).map(([key, value]) => (
                          <span
                            key={key}
                            className="rounded bg-slate-100 px-1.5 py-0.5 text-[9.5px] text-slate-600"
                          >
                            {key}={value}
                          </span>
                        ))}
                        {labels.length > 3 ? (
                          <span className="text-[9.5px] text-faint">+{labels.length - 3}</span>
                        ) : null}
                      </div>
                    </td>
                    <td className="px-2 py-2.5 text-right">
                      <ChevronRight className="h-3.5 w-3.5 text-slate-300" />
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      <div className="border-t border-line px-4 py-2.5 text-[10.5px] text-muted">
        Name supports * and ? wildcards. Labels accept key or key=value filters. Cost is the monthly run-rate of the
        resource; sizes for disks, buckets, databases and log buckets are normalised to GB.
      </div>

      <Drawer
        open={selected !== null}
        onClose={() => setSelected(null)}
        title={selected?.name ?? 'Resource'}
        subtitle={
          selected ? `${selected.service} · ${selected.projectName} · ${environmentLabel(selected.environment)}` : ''
        }
      >
        {selected ? (
          <div className="space-y-4">
            <div className="grid grid-cols-2 gap-3">
              <Stat label="Monthly cost" value={money(selected.monthlyCost)} />
              <Stat label="Potential saving" value={money(selected.potentialSavings)} />
              <Stat label="Size" value={sizeLabel(selected)} />
              <Stat
                label="Compute"
                value={
                  selected.vCpu !== null
                    ? `${number(selected.vCpu, 0)} vCPU · ${number(selected.memoryGb ?? 0, 0)} GB`
                    : '—'
                }
              />
            </div>
            <dl className="divide-y divide-line rounded-xl border border-line">
              <Row label="Resource type" value={humanize(selected.resourceType)} />
              <Row label="Status" value={humanize(selected.status)} />
              <Row label="Project" value={`${selected.projectName} (${selected.projectId})`} />
              <Row label="Usecase" value={selected.usecase} />
              <Row label="Region / zone" value={`${selected.region || '—'} · ${selected.zone || 'global'}`} />
              <Row label="Configuration" value={configuration(selected)} />
              {selected.retentionDays !== null ? (
                <Row label="Retention" value={`${selected.retentionDays} days`} />
              ) : null}
              {selected.accessPct !== null ? (
                <Row label="Access rate" value={percent(selected.accessPct, 0)} />
              ) : null}
              {selected.dailyIngestGb !== null ? (
                <Row label="Daily ingest" value={`${number(selected.dailyIngestGb, 1)} GB/day`} />
              ) : null}
            </dl>
            <div>
              <div className="mb-2 text-[10px] font-semibold uppercase tracking-[0.07em] text-faint">Labels</div>
              <div className="flex flex-wrap gap-1.5">
                {Object.entries(selected.labels).map(([key, value]) => (
                  <span key={key} className="rounded-lg bg-slate-100 px-2 py-1 text-[11px] text-slate-700">
                    {key}={value}
                  </span>
                ))}
              </div>
            </div>
          </div>
        ) : null}
      </Drawer>
    </Card>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl border border-line bg-slate-50/60 px-3 py-2">
      <div className="text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">{label}</div>
      <div className="num mt-1 text-[14px] font-semibold text-ink">{value}</div>
    </div>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-start justify-between gap-4 px-3 py-2">
      <dt className="text-[11px] text-muted">{label}</dt>
      <dd className="max-w-[62%] text-right text-[11.5px] text-ink">{value}</dd>
    </div>
  );
}
