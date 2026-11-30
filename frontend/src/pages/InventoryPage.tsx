import { useMemo, useState } from 'react';
import { AlertTriangle, ChevronRight, Cloud, Database, FileText, HardDrive, Layers } from 'lucide-react';
import { buildParams, useResourceFootprint } from '../lib/api';
import { useFilters } from '../lib/filters';
import { environmentLabel, formatStorage, humanize, number, percent } from '../lib/format';
import type { ResourceFootprint } from '../lib/types';
import { ServiceDetailPanel } from '../components/ServiceDetailPanel';
import {
  Badge,
  Card,
  CardHeader,
  EmptyState,
  KpiCard,
  LoadingPanel,
  PageHeader,
  Progress,
  statusTone,
} from '../components/ui';
import { Select } from '../components/Select';

const SERVICE_ORDER = ['Compute Engine', 'Cloud Storage', 'Cloud SQL', 'Cloud Logging'] as const;

const SERVICE_ICONS: Record<string, typeof HardDrive> = {
  'Compute Engine': HardDrive,
  'Cloud Storage': Cloud,
  'Cloud SQL': Database,
  'Cloud Logging': FileText,
};

const SERVICE_ACCENTS: Record<string, 'blue' | 'green' | 'violet' | 'amber'> = {
  'Compute Engine': 'blue',
  'Cloud Storage': 'green',
  'Cloud SQL': 'violet',
  'Cloud Logging': 'amber',
};

export default function InventoryPage() {
  const { filter } = useFilters();
  const [service, setService] = useState('all');
  const [detail, setDetail] = useState<{ service: string; projectId?: string } | null>(null);

  const params = buildParams(filter);
  if (service !== 'all') {
    params.set('service', service);
  }
  const footprint = useResourceFootprint(params);
  const data = footprint.data;
  const services = data?.services ?? [];
  const items = data?.items ?? [];
  const summary = data?.summary;

  const byProject = useMemo(() => {
    const map = new Map<
      string,
      { projectId: string; projectName: string; environment: string; total: number; rows: Map<string, ResourceFootprint> }
    >();
    for (const item of items) {
      const entry = map.get(item.projectId) ?? {
        projectId: item.projectId,
        projectName: item.projectName,
        environment: item.environment,
        total: 0,
        rows: new Map<string, ResourceFootprint>(),
      };
      entry.rows.set(item.service, item);
      entry.total += item.sizeGb;
      map.set(item.projectId, entry);
    }
    return [...map.values()].sort((left, right) => right.total - left.total);
  }, [items]);

  const rowFor = (name: string) => services.find((row) => row.service === name);

  if (footprint.isLoading && !data) {
    return (
      <div className="space-y-4">
        <PageHeader
          eyebrow="Monitor"
          title="Resource inventory"
          description="Provisioned and stored capacity for Compute Engine, Cloud Storage, Cloud SQL and Cloud Logging."
        />
        <LoadingPanel label="Pulling the GCP resource footprint" height={420} />
      </div>
    );
  }

  if (!data) {
    return (
      <div className="space-y-4">
        <PageHeader
          eyebrow="Monitor"
          title="Resource inventory"
          description="Provisioned and stored capacity for Compute Engine, Cloud Storage, Cloud SQL and Cloud Logging."
        />
        <Card>
          <EmptyState
            icon={AlertTriangle}
            title="Could not load the resource footprint"
            description="Check that the API is running, then retry the query."
          />
        </Card>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Monitor"
        title="Resource inventory"
        description={`Provisioned and stored capacity pulled from the ${summary?.windowDays ?? 30}-day Cloud Billing usage snapshot and joined to the live inventory. Sizes are normalised to GB so Compute Engine, Cloud Storage, Cloud SQL and Cloud Logging are directly comparable.`}
        actions={
          <div className="flex items-center gap-2">
            <Badge tone="blue">{data.summary.source === 'bigquery' ? 'BigQuery live' : 'Synthetic dataset'}</Badge>
            <Badge tone="slate">As of {data.summary.asOf}</Badge>
          </div>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {SERVICE_ORDER.map((name) => {
          const row = rowFor(name);
          const Icon = SERVICE_ICONS[name] ?? Layers;
          return (
            <KpiCard
              key={name}
              label={name}
              value={formatStorage(row?.sizeGb ?? 0)}
              icon={Icon}
              accent={SERVICE_ACCENTS[name]}
              footer={
                <span className="text-[11.5px] text-muted">
                  {name === 'Compute Engine'
                    ? `${number(row?.resources ?? 0)} instances · ${number(row?.vCpu ?? 0, 1)} vCPU`
                    : name === 'Cloud Logging'
                      ? `${number(row?.resources ?? 0)} log buckets · ${number(row?.dailyIngestGb ?? 0, 1)} GB/day`
                      : `${number(row?.resources ?? 0)} ${name === 'Cloud Storage' ? 'buckets' : 'instances'}`}
                </span>
              }
            />
          );
        })}
      </div>

      <Card>
        <CardHeader
          title="Footprint by service"
          subtitle="Pulled capacity per service. Click a service row to drill into names, labels, zones and cost."
          actions={
            <div className="flex items-center gap-2">
              <Badge tone="slate">{formatStorage(summary?.totalSizeGb ?? 0)} total</Badge>
              <Select
                value={service}
                onChange={setService}
                options={[
                  { value: 'all', label: 'All services' },
                  ...SERVICE_ORDER.map((name) => ({ value: name, label: name })),
                ]}
                className="w-[170px]"
              />
            </div>
          }
        />
        {services.length === 0 ? (
          <EmptyState
            icon={Layers}
            title="No resources for this filter"
            description="Clear the project, environment or service filter to widen the footprint."
          />
        ) : (
          <div className="mt-3 overflow-x-auto px-1 pb-2">
            <table className="w-full min-w-[760px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Service</th>
                  <th className="px-3 py-2 text-right">Resources</th>
                  <th className="px-3 py-2 text-right">Size</th>
                  <th className="px-3 py-2">Share</th>
                  <th className="px-3 py-2 text-right">vCPU</th>
                  <th className="px-3 py-2 text-right">Log ingest</th>
                  <th className="px-3 py-2 text-right">Projects</th>
                  <th className="px-2 py-2" />
                </tr>
              </thead>
              <tbody>
                {services.map((row) => {
                  const Icon = SERVICE_ICONS[row.service] ?? Layers;
                  return (
                    <tr
                      key={row.service}
                      data-testid={`footprint-service-${row.service}`}
                      onClick={() => setDetail({ service: row.service })}
                      className="cursor-pointer border-t border-line/70 hover:bg-slate-50/60"
                    >
                      <td className="px-3 py-2.5">
                        <div className="flex items-center gap-2">
                          <span className="grid h-7 w-7 place-items-center rounded-lg bg-slate-100 text-slate-600">
                            <Icon className="h-3.5 w-3.5" strokeWidth={1.9} />
                          </span>
                          <div>
                            <div className="text-[12px] font-medium text-ink">{row.service}</div>
                            <div className="text-[10px] text-faint">{humanize(row.resourceType)}</div>
                          </div>
                        </div>
                      </td>
                      <td className="num px-3 py-2.5 text-right text-[12px] text-ink">{number(row.resources)}</td>
                      <td className="num px-3 py-2.5 text-right text-[12px] font-semibold text-ink">
                        {formatStorage(row.sizeGb)}
                      </td>
                      <td className="px-3 py-2.5">
                        <div className="flex items-center gap-2">
                          <Progress value={row.sharePct} className="w-[110px]" />
                          <span className="num w-10 text-right text-[11px] text-slate-600">
                            {percent(row.sharePct, 1)}
                          </span>
                        </div>
                      </td>
                      <td className="num px-3 py-2.5 text-right text-[11.5px] text-slate-600">
                        {row.vCpu > 0 ? number(row.vCpu, 1) : '—'}
                      </td>
                      <td className="num px-3 py-2.5 text-right text-[11.5px] text-slate-600">
                        {row.dailyIngestGb > 0 ? `${number(row.dailyIngestGb, 1)} GB/day` : '—'}
                      </td>
                      <td className="num px-3 py-2.5 text-right text-[11.5px] text-slate-600">
                        {number(row.projects)}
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
      </Card>

      {detail ? (
        <ServiceDetailPanel
          service={detail.service}
          projectId={detail.projectId}
          onClose={() => setDetail(null)}
        />
      ) : null}

      <Card>
        <CardHeader
          title="Footprint by project"
          subtitle={`${byProject.length} projects · click a service cell to drill into that project's resources`}
        />
        {byProject.length === 0 ? (
          <EmptyState
            icon={Layers}
            title="No project footprint"
            description="Adjust the global project and environment filters to see capacity by project."
          />
        ) : (
          <div className="mt-3 overflow-x-auto px-1 pb-2">
            <table className="w-full min-w-[900px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Project</th>
                  {SERVICE_ORDER.map((name) => (
                    <th key={name} className="px-3 py-2 text-right">
                      {name}
                    </th>
                  ))}
                  <th className="px-3 py-2 text-right">Total</th>
                </tr>
              </thead>
              <tbody>
                {byProject.map((project) => (
                  <tr key={project.projectId} className="border-t border-line/70 hover:bg-slate-50/60">
                    <td className="max-w-[240px] px-3 py-2.5">
                      <div className="truncate text-[12px] font-medium text-ink">{project.projectName}</div>
                      <div className="mt-0.5 flex items-center gap-1.5">
                        <Badge tone={statusTone(project.environment)}>{environmentLabel(project.environment)}</Badge>
                        <span className="truncate text-[10px] text-faint">{project.projectId}</span>
                      </div>
                    </td>
                    {SERVICE_ORDER.map((name) => {
                      const row = project.rows.get(name);
                      return (
                        <td
                          key={name}
                          onClick={() => setDetail({ service: name, projectId: project.projectId })}
                          className="cursor-pointer px-3 py-2.5 text-right hover:bg-slate-100/70"
                          title={`Drill into ${name} for ${project.projectName}`}
                        >
                          <div className="num text-[11.5px] text-ink">{row ? formatStorage(row.sizeGb) : '—'}</div>
                          <div className="text-[10px] text-faint">
                            {row && row.resourceCount > 0 ? `${number(row.resourceCount)} res` : ''}
                          </div>
                        </td>
                      );
                    })}
                    <td className="num px-3 py-2.5 text-right text-[12px] font-semibold text-ink">
                      {formatStorage(project.total)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="border-t border-line px-4 py-2.5 text-[10.5px] text-muted">
          Storage sizes come from the GB-month usage quantity returned by the GCP billing export. Compute vCPU is the
          trailing {summary?.windowDays ?? 30}-day instance core hours divided by the hours in the window. Log ingest is
          the GiB ingested over the same window. Resource counts are joined from the inventory snapshot, so a service can
          show a size without a count when the resource table is not configured.
        </div>
      </Card>
    </div>
  );
}
