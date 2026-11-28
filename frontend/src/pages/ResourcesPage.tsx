import { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ChevronRight,
  Gauge,
  PiggyBank,
  PowerOff,
  Server,
  ShieldAlert,
  Sparkles,
} from 'lucide-react';
import { useResources } from '../lib/api';
import { useFilters } from '../lib/filters';
import { environmentLabel, humanize, money, number, percent } from '../lib/format';
import type { Resource } from '../lib/types';
import {
  Badge,
  Card,
  CardHeader,
  EmptyState,
  KpiCard,
  LoadingPanel,
  PageHeader,
  UtilBar,
  buttonClass,
  statusTone,
} from '../components/ui';
import { SearchInput, Select } from '../components/Select';
import { Drawer } from '../components/Drawer';

const TYPE_LABELS: Record<string, string> = {
  VM: 'Compute instance',
  DISK: 'Persistent disk',
  SNAPSHOT: 'Snapshot',
  BUCKET: 'Storage bucket',
  CLOUD_SQL: 'Cloud SQL',
  REDIS: 'Memorystore',
  GKE_NODE_POOL: 'GKE node pool',
  LOAD_BALANCER: 'Load balancer',
  STATIC_IP: 'Static IP',
  LOGGING_BUCKET: 'Logging bucket',
  COMPOSER: 'Cloud Composer',
  VERTEX_ENDPOINT: 'Vertex AI endpoint',
  BIGQUERY_DATASET: 'BigQuery dataset',
};

export default function ResourcesPage() {
  const { meta } = useFilters();
  const [type, setType] = useState('all');
  const [environment, setEnvironment] = useState('all');
  const [status, setStatus] = useState('all');
  const [maxCpu, setMaxCpu] = useState('all');
  const [search, setSearch] = useState('');
  const [selected, setSelected] = useState<Resource | null>(null);

  const params = new URLSearchParams();
  if (type !== 'all') params.set('type', type);
  if (environment !== 'all') params.set('env', environment);
  if (status !== 'all') params.set('status', status);
  if (maxCpu !== 'all') params.set('maxCpu', maxCpu);
  if (search.trim()) params.set('q', search.trim());

  const resources = useResources(params);
  const summary = resources.data?.summary;
  const items = resources.data?.items ?? [];

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Optimise"
        title="Resource efficiency"
        description="Idle, unattached and under-utilised resources across eu-west2 and eu-west1. Each row is a candidate to remove or resize — with the saving already estimated."
        actions={
          <Link to="/recommendations" className={buttonClass('secondary')}>
            <Sparkles className="h-3.5 w-3.5" />
            Convert to recommendation
          </Link>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <KpiCard
          label="Resources with findings"
          value={number(summary?.total ?? 0)}
          icon={Server}
          accent="blue"
          footer={<span className="text-[11.5px] text-muted">{environment === 'all' ? 'All environments' : environmentLabel(environment)}</span>}
        />
        <KpiCard
          label="Idle or unused"
          value={number(summary?.idle ?? 0)}
          icon={PowerOff}
          accent="amber"
          footer={<span className="text-[11.5px] text-muted">Stopped work, orphaned disks, unused IPs</span>}
        />
        <KpiCard
          label="Under-utilised"
          value={number(summary?.underutilised ?? 0)}
          icon={Gauge}
          accent="violet"
          footer={<span className="text-[11.5px] text-muted">Rightsizing and tiering candidates</span>}
        />
        <KpiCard
          label="Monthly savings available"
          value={money(summary?.potentialSavings ?? 0)}
          icon={PiggyBank}
          accent="green"
          footer={
            <span className="text-[11.5px] text-muted">
              Against {money(summary?.monthlyCost ?? 0)} of flagged monthly cost
            </span>
          }
        />
      </div>

      <Card>
        <CardHeader
          title="Inventory findings"
          subtitle="Sorted by estimated monthly saving"
          actions={
            <div className="flex items-center gap-2">
              <Badge tone="slate">{items.length} shown</Badge>
              <Badge tone="slate">
                Target &lt; 25% CPU
              </Badge>
            </div>
          }
        />
        <div className="flex flex-wrap items-center gap-2 border-t border-line px-4 py-2.5">
          <Select
            value={type}
            onChange={setType}
            options={[
              { value: 'all', label: 'All resource types' },
              ...Object.entries(TYPE_LABELS).map(([value, label]) => ({ value, label })),
            ]}
            className="w-[170px]"
          />
          <Select
            value={environment}
            onChange={setEnvironment}
            options={[
              { value: 'all', label: 'All environments' },
              ...meta.environments.map((value) => ({ value, label: environmentLabel(value) })),
            ]}
            className="w-[150px]"
          />
          <Select
            value={status}
            onChange={setStatus}
            options={[
              { value: 'all', label: 'Any status' },
              { value: 'RUNNING', label: 'Running' },
              { value: 'UNATTACHED', label: 'Unattached' },
              { value: 'ACTIVE', label: 'Active' },
              { value: 'RESERVED', label: 'Reserved' },
            ]}
            className="w-[135px]"
          />
          <Select
            value={maxCpu}
            onChange={setMaxCpu}
            options={[
              { value: 'all', label: 'Any utilisation' },
              { value: '5', label: 'CPU < 5%' },
              { value: '10', label: 'CPU < 10%' },
              { value: '25', label: 'CPU < 25%' },
            ]}
            className="w-[145px]"
          />
          <SearchInput value={search} onChange={setSearch} placeholder="Search name or project" className="w-[220px]" />
        </div>

        {resources.isLoading && !resources.data ? (
          <div className="p-4">
            <LoadingPanel height={320} label="Scanning resource inventory" />
          </div>
        ) : items.length === 0 ? (
          <EmptyState
            icon={ShieldAlert}
            title="No findings for this filter"
            description="Every resource in this slice is right-sized. Clear a filter to widen the scan."
          />
        ) : (
          <div className="overflow-x-auto px-1 pb-2">
            <table className="w-full min-w-[1040px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Resource</th>
                  <th className="px-3 py-2">Project / env</th>
                  <th className="px-3 py-2">Location</th>
                  <th className="px-3 py-2">Status</th>
                  <th className="px-3 py-2">CPU</th>
                  <th className="px-3 py-2">Memory</th>
                  <th className="px-3 py-2">Finding</th>
                  <th className="px-3 py-2 text-right">Monthly cost</th>
                  <th className="px-3 py-2 text-right">Saving</th>
                  <th className="w-8 px-2 py-2" />
                </tr>
              </thead>
              <tbody>
                {items.map((resource) => (
                  <tr
                    key={resource.id}
                    onClick={() => setSelected(resource)}
                    className="cursor-pointer border-t border-line/70 hover:bg-slate-50/60"
                  >
                    <td className="max-w-[220px] px-3 py-2">
                      <div className="truncate text-[12px] font-medium text-ink">{resource.name}</div>
                      <div className="truncate text-[10px] text-faint">
                        {TYPE_LABELS[resource.type] ?? humanize(resource.type)} · {resource.machineType}
                      </div>
                    </td>
                    <td className="px-3 py-2">
                      <div className="truncate text-[11.5px] text-slate-700">{resource.projectName}</div>
                      <Badge tone={statusTone(resource.environment)} className="mt-0.5">
                        {environmentLabel(resource.environment)}
                      </Badge>
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 text-[11px] text-slate-600">
                      {resource.zone || resource.region}
                    </td>
                    <td className="px-3 py-2">
                      <Badge tone={resource.status === 'RUNNING' || resource.status === 'ACTIVE' ? 'green' : 'amber'}>
                        {resource.status.toLowerCase()}
                      </Badge>
                    </td>
                    <td className="px-3 py-2">
                      <UtilBar value={resource.cpuPct} />
                    </td>
                    <td className="px-3 py-2">
                      <UtilBar value={resource.memoryPct} />
                    </td>
                    <td className="max-w-[280px] px-3 py-2">
                      <div className="line-clamp-2 text-[11px] text-slate-600">{resource.finding}</div>
                    </td>
                    <td className="num whitespace-nowrap px-3 py-2 text-right text-[11.5px] text-ink">
                      {money(resource.monthlyCost)}
                    </td>
                    <td className="num whitespace-nowrap px-3 py-2 text-right text-[12px] font-semibold text-emerald-600">
                      {money(resource.potentialSavings)}
                    </td>
                    <td className="px-2 py-2">
                      <ChevronRight className="h-3.5 w-3.5 text-slate-300" />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="flex flex-wrap items-center gap-4 border-t border-line px-4 py-2.5 text-[10.5px] text-muted">
          <span className="flex items-center gap-1.5">
            <span className="h-1.5 w-4 rounded-full bg-rose-500" /> &lt; 10% utilisation
          </span>
          <span className="flex items-center gap-1.5">
            <span className="h-1.5 w-4 rounded-full bg-amber-500" /> 10–25%
          </span>
          <span className="flex items-center gap-1.5">
            <span className="h-1.5 w-4 rounded-full bg-emerald-500" /> 25–60%
          </span>
          <span className="ml-auto">Utilisation measured over the trailing 14 days</span>
        </div>
      </Card>

      <Drawer
        open={!!selected}
        onClose={() => setSelected(null)}
        title={selected?.name ?? ''}
        subtitle={
          selected
            ? `${TYPE_LABELS[selected.type] ?? humanize(selected.type)} · ${selected.projectName} · ${environmentLabel(selected.environment)}`
            : undefined
        }
        footer={
          selected ? (
            <div className="flex items-center justify-between">
              <Link to="/recommendations" className={buttonClass('primary')}>
                <Sparkles className="h-3.5 w-3.5" />
                View optimisation plan
              </Link>
              <span className="text-[10.5px] text-muted">{selected.ruleId}</span>
            </div>
          ) : null
        }
      >
        {selected ? (
          <div className="space-y-4">
            <div className="rounded-xl border border-amber-100 bg-amber-50/60 p-3.5">
              <div className="text-[9.5px] font-semibold uppercase tracking-[0.1em] text-amber-700">
                Finding
              </div>
              <div className="mt-1 text-[12px] font-medium text-amber-900">{selected.finding}</div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <Metric label="Monthly cost" value={money(selected.monthlyCost)} />
              <Metric label="Potential saving" value={money(selected.potentialSavings)} tone="text-emerald-600" />
              <Metric
                label="Saving ratio"
                value={
                  selected.monthlyCost > 0
                    ? percent((selected.potentialSavings / selected.monthlyCost) * 100)
                    : '—'
                }
              />
              <Metric label="Monthly run-rate after fix" value={money(Math.max(0, selected.monthlyCost - selected.potentialSavings))} />
            </div>

            <div>
              <div className="mb-2 text-[10px] font-semibold uppercase tracking-[0.1em] text-muted">
                Utilisation (14 days)
              </div>
              <div className="space-y-2.5 rounded-lg border border-line p-3">
                <UtilRow label="CPU" value={selected.cpuPct} />
                <UtilRow label="Memory" value={selected.memoryPct} />
                <UtilRow label="Disk" value={selected.diskUsedPct} />
                {selected.lastActiveDays !== null ? (
                  <div className="flex items-center justify-between text-[11px]">
                    <span className="text-muted">Inactive for</span>
                    <span className="num font-medium text-ink">{selected.lastActiveDays} days</span>
                  </div>
                ) : null}
              </div>
            </div>

            <div className="rounded-lg border border-blue-100 bg-blue-50/60 p-3">
              <div className="text-[9.5px] font-semibold uppercase tracking-[0.1em] text-blue-700">
                Recommended action
              </div>
              <div className="mt-1 text-[12px] font-medium text-blue-900">{selected.recommendation}</div>
            </div>

            <div>
              <div className="mb-1.5 text-[10px] font-semibold uppercase tracking-[0.1em] text-muted">
                Resource details
              </div>
              <div className="space-y-1.5 rounded-lg border border-line p-3 text-[11.5px]">
                <DetailRow label="Resource ID" value={selected.id} />
                <DetailRow label="Type" value={TYPE_LABELS[selected.type] ?? humanize(selected.type)} />
                <DetailRow label="Configuration" value={selected.machineType} />
                <DetailRow label="Project" value={`${selected.projectName} (${selected.projectId})`} />
                <DetailRow label="Use case" value={humanize(selected.usecase)} />
                <DetailRow label="Region / zone" value={selected.zone ? `${selected.region} · ${selected.zone}` : selected.region} />
                <DetailRow label="Status" value={selected.status} />
                <DetailRow label="Rule" value={selected.ruleId} />
              </div>
            </div>

            <div className="rounded-lg border border-line bg-slate-50/60 p-3 text-[10.5px] leading-relaxed text-muted">
              This resource appears because the utilisation check is below the FinOps threshold. Confirm the workload
              owner and maintenance window before applying the change. No recommendation modifies customer-facing
              capacity without a p95 guardrail.
            </div>
          </div>
        ) : null}
      </Drawer>

      <div className="text-[10.5px] text-faint">
        Data through {meta.maxDate}. Utilisation is synthetic for this environment but follows the same schema as the
        Cloud Monitoring export used in production.
      </div>
    </div>
  );
}

function Metric({ label, value, tone = 'text-ink' }: { label: string; value: string; tone?: string }) {
  return (
    <div className="rounded-lg border border-line bg-white px-3 py-2">
      <div className="text-[9.5px] uppercase tracking-[0.07em] text-faint">{label}</div>
      <div className={`num mt-0.5 text-[14px] font-semibold ${tone}`}>{value}</div>
    </div>
  );
}

function UtilRow({ label, value }: { label: string; value: number | null }) {
  return (
    <div className="flex items-center gap-3">
      <span className="w-12 text-[11px] text-muted">{label}</span>
      <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-slate-100">
        <div
          className={`h-full rounded-full ${
            value === null
              ? 'bg-slate-200'
              : value < 10
                ? 'bg-rose-500'
                : value < 25
                  ? 'bg-amber-500'
                  : value < 60
                    ? 'bg-emerald-500'
                    : 'bg-blue-500'
          }`}
          style={{ width: `${Math.min(100, value ?? 0)}%` }}
        />
      </div>
      <span className="num w-10 text-right text-[11px] text-slate-600">
        {value === null ? '—' : `${Math.round(value)}%`}
      </span>
    </div>
  );
}

function DetailRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-start justify-between gap-3">
      <span className="shrink-0 text-[10.5px] text-muted">{label}</span>
      <span className="min-w-0 break-words text-right text-[11px] font-medium text-ink">{value}</span>
    </div>
  );
}
