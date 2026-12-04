import { useMemo, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Activity,
  AlertTriangle,
  Boxes,
  ChevronRight,
  Cpu,
  MemoryStick,
  RefreshCw,
  Server,
  TrendingDown,
} from 'lucide-react';
import {
  buildParams,
  refreshGkeScan,
  useGkeNodes,
  useGkeOverview,
  useGkePods,
  useGkeStatus,
} from '../lib/api';
import { useFilters } from '../lib/filters';
import { environmentLabel, humanize, money, number, percent } from '../lib/format';
import type { GkeGroup, GkeNode, GkePod } from '../lib/types';
import { Drawer } from '../components/Drawer';
import { Select } from '../components/Select';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  EmptyState,
  KpiCard,
  LoadingPanel,
  PageHeader,
  Segmented,
  UtilBar,
  statusTone,
} from '../components/ui';
import type { BadgeTone } from '../components/ui';

type Dimension = 'usecase' | 'environment' | 'project' | 'cluster' | 'namespace';

const DIMENSIONS: { value: Dimension; label: string }[] = [
  { value: 'usecase', label: 'Use case' },
  { value: 'environment', label: 'Environment' },
  { value: 'project', label: 'Project' },
  { value: 'cluster', label: 'Cluster' },
  { value: 'namespace', label: 'Namespace' },
];

const IDLE_REASON_LABEL: Record<string, string> = {
  'empty-node': 'Empty node',
  'requested-not-used': 'Reserved but unused',
  fragmented: 'Fragmented',
  'low-utilisation': 'Low utilisation',
  'gpu-bound': 'GPU-bound',
  healthy: 'Healthy',
};

const IDLE_REASON_TONE: Record<string, BadgeTone> = {
  'empty-node': 'red',
  'requested-not-used': 'amber',
  fragmented: 'violet',
  'low-utilisation': 'amber',
  'gpu-bound': 'blue',
  healthy: 'green',
};

function reasonLabel(reason: string): string {
  return IDLE_REASON_LABEL[reason] ?? humanize(reason);
}

function reasonTone(reason: string): BadgeTone {
  return IDLE_REASON_TONE[reason] ?? 'slate';
}

function drillParams(dimension: Dimension, group: GkeGroup): Record<string, string> {
  const params: Record<string, string> = {};
  if (group.projectId) {
    params.project = group.projectId;
  }
  if (dimension === 'environment' && group.environment) {
    params.env = group.environment;
  }
  if (dimension === 'usecase' && group.usecase) {
    params.usecase = group.usecase;
  }
  if (dimension === 'namespace') {
    if (group.cluster) {
      params.cluster = group.cluster;
    }
    if (group.namespace) {
      params.namespace = group.namespace;
    }
  }
  if (dimension === 'cluster' && group.cluster) {
    params.cluster = group.cluster;
  }
  return params;
}

export default function KubernetesPage() {
  const { filter } = useFilters();
  const [dimension, setDimension] = useState<Dimension>('usecase');
  const [groupSort, setGroupSort] = useState('waste');
  const [drill, setDrill] = useState<{
    title: string;
    subtitle: string;
    params: Record<string, string>;
  } | null>(null);
  const [nodeDrill, setNodeDrill] = useState<GkeNode | null>(null);

  const overviewParams = buildParams(filter, { dimension, sort: groupSort });
  const overview = useGkeOverview(overviewParams);
  const nodesParams = buildParams(filter, { sort: 'waste' });
  const nodes = useGkeNodes(nodesParams);
  const status = useGkeStatus();
  const queryClient = useQueryClient();
  const scan = useMutation({
    mutationFn: refreshGkeScan,
    onSuccess: () => queryClient.invalidateQueries(),
  });

  const podParams = useMemo(() => {
    if (!drill) {
      return null;
    }
    const params = buildParams(filter);
    Object.entries(drill.params).forEach(([key, value]) => {
      if (value) {
        params.set(key, value);
      }
    });
    params.set('sort', 'waste');
    return params;
  }, [drill, filter]);
  const pods = useGkePods(podParams ?? new URLSearchParams(), Boolean(podParams));

  const data = overview.data;
  const nodeData = nodes.data;
  const summary = data?.summary;
  const groups = data?.groups ?? [];
  const scanStatus = status.data;

  if (overview.isLoading && !data) {
    return (
      <div className="space-y-4">
        <PageHeader
          eyebrow="Optimise"
          title="Kubernetes efficiency"
          description="Hourly scan of every GKE pod and node: average CPU and memory per workload, cost attribution and the reason capacity is idle."
        />
        <LoadingPanel label="Scanning pods and nodes" height={420} />
      </div>
    );
  }

  if (!data) {
    return (
      <div className="space-y-4">
        <PageHeader
          eyebrow="Optimise"
          title="Kubernetes efficiency"
          description="Hourly scan of every GKE pod and node: average CPU and memory per workload, cost attribution and the reason capacity is idle."
        />
        <Card>
          <EmptyState
            icon={AlertTriangle}
            title="Could not load the GKE scan"
            description="Check that the API is running, then retry the scan."
          />
        </Card>
      </div>
    );
  }

  const intervalMinutes = Math.max(1, Math.round((summary?.scanIntervalSeconds ?? 3600) / 60));
  const lastScan = summary?.capturedAt
    ? new Date(summary.capturedAt).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
    : '—';

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Optimise"
        title="Kubernetes efficiency"
        description={`Every pod and node is scanned ${intervalMinutes >= 60 ? 'every hour' : `every ${intervalMinutes} minutes`} through the Cloud Monitoring API and averaged over the last ${summary?.windowMinutes ?? 60} minutes. Start with the largest use case, then drill into its pods and the node capacity they reserve.`}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <Badge tone={data.summary.source === 'monitoring' ? 'green' : 'blue'}>
              {data.summary.source === 'monitoring' ? 'Monitoring live' : 'Synthetic dataset'}
            </Badge>
            <Badge tone="slate">Scan {lastScan} · {summary?.windowMinutes ?? 60}m window</Badge>
            <Button onClick={() => scan.mutate()} disabled={scan.isPending}>
              <RefreshCw className={scan.isPending ? 'h-3.5 w-3.5 animate-spin' : 'h-3.5 w-3.5'} />
              {scan.isPending ? 'Scanning…' : 'Scan now'}
            </Button>
          </div>
        }
      />

      {scanStatus?.lastError ? (
        <div className="flex items-start gap-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-[11.5px] text-amber-800">
          <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <div>
            <span className="font-semibold">Last Cloud Monitoring pull failed.</span> Showing the previous snapshot.
            <div className="mt-0.5 line-clamp-2 text-[10.5px] text-amber-700">{scanStatus.lastError}</div>
          </div>
        </div>
      ) : null}

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3 2xl:grid-cols-6">
        <KpiCard
          label="Pods scanned"
          value={number(summary?.pods ?? 0)}
          icon={Boxes}
          accent="blue"
          footer={
            <span className="text-[11.5px] text-muted">
              {number(summary?.namespaces ?? 0)} namespaces · {number(summary?.clusters ?? 0)} clusters
            </span>
          }
        />
        <KpiCard
          label="Avg CPU (capacity)"
          value={percent(summary?.avgCpuUtilPct ?? 0)}
          icon={Cpu}
          accent="violet"
          footer={
            <span className="text-[11.5px] text-muted">
              {percent(summary?.requestedCpuUtilPct ?? 0)} of requests used
            </span>
          }
        />
        <KpiCard
          label="Avg memory"
          value={percent(summary?.avgMemoryUtilPct ?? 0)}
          icon={MemoryStick}
          accent="green"
          footer={
            <span className="text-[11.5px] text-muted">
              {percent(summary?.requestedMemoryUtilPct ?? 0)} of requests used
            </span>
          }
        />
        <KpiCard
          label="Idle pods"
          value={number(summary?.idlePods ?? 0)}
          icon={Activity}
          accent="amber"
          footer={
            <span className="text-[11.5px] text-muted">
              {number(summary?.overProvisionedPods ?? 0)} over-requested
            </span>
          }
        />
        <KpiCard
          label="Node spend / month"
          value={money(summary?.monthlyNodeCost ?? 0)}
          icon={Server}
          accent="slate"
          footer={
            <span className="text-[11.5px] text-muted">
              {number(summary?.nodes ?? 0)} nodes · {number(summary?.idleNodes ?? 0)} with idle capacity
            </span>
          }
        />
        <KpiCard
          label="Reclaimable waste"
          value={money(summary?.wastedMonthlyCost ?? 0)}
          icon={TrendingDown}
          accent="amber"
          footer={
            <span className="text-[11.5px] text-muted">
              largest: {summary?.topWasteUsecase || '—'} ({money(summary?.topWasteUsecaseMonthlyCost ?? 0)})
            </span>
          }
        />
      </div>

      <Card>
        <CardHeader
          title={`Waste by ${DIMENSIONS.find((item) => item.value === dimension)?.label.toLowerCase() ?? 'use case'}`}
          subtitle="Ranked by recoverable monthly waste. Click a row to see the pods behind it, their requests and the exact optimisation."
          actions={
            <div className="flex flex-wrap items-center gap-2">
              <Segmented options={DIMENSIONS} value={dimension} onChange={setDimension} />
              <Select
                value={groupSort}
                onChange={setGroupSort}
                options={[
                  { value: 'waste', label: 'Sort: waste' },
                  { value: 'cost', label: 'Sort: cost' },
                  { value: 'cpu', label: 'Sort: CPU %' },
                  { value: 'memory', label: 'Sort: memory %' },
                  { value: 'pods', label: 'Sort: pods' },
                ]}
                className="w-[150px]"
              />
            </div>
          }
        />
        {groups.length === 0 ? (
          <EmptyState
            icon={Boxes}
            title="No pods for this filter"
            description="Clear the global project and environment filters to widen the scan."
          />
        ) : (
          <div className="mt-3 overflow-x-auto px-1 pb-2">
            <table className="w-full min-w-[1040px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Group</th>
                  <th className="px-3 py-2 text-right">Pods</th>
                  <th className="px-3 py-2 text-right">Nodes</th>
                  <th className="px-3 py-2">CPU of requests</th>
                  <th className="px-3 py-2">Memory of requests</th>
                  <th className="px-3 py-2 text-right">Cost / month</th>
                  <th className="px-3 py-2 text-right">Waste / month</th>
                  <th className="px-3 py-2 text-right">Idle</th>
                  <th className="px-2 py-2" />
                </tr>
              </thead>
              <tbody>
                {groups.map((group) => (
                  <tr
                    key={group.key}
                    data-testid={`gke-group-${group.key}`}
                    onClick={() =>
                      setDrill({
                        title: group.label,
                        subtitle: `${humanize(dimension)} drill-down · ${group.pods} pods · ${money(group.wastedMonthlyCost)} monthly waste`,
                        params: drillParams(dimension, group),
                      })
                    }
                    className="cursor-pointer border-t border-line/70 hover:bg-slate-50/60"
                  >
                    <td className="max-w-[260px] px-3 py-2.5">
                      <div className="truncate text-[12px] font-medium text-ink">{group.label}</div>
                      <div className="mt-0.5 flex flex-wrap items-center gap-1.5">
                        {group.environment ? (
                          <Badge tone={statusTone(group.environment)}>{environmentLabel(group.environment)}</Badge>
                        ) : null}
                        {group.projectName && group.projectName !== group.label ? (
                          <span className="truncate text-[10px] text-faint">{group.projectName}</span>
                        ) : null}
                        {group.cluster ? (
                          <span className="truncate text-[10px] text-faint">{group.cluster}</span>
                        ) : null}
                      </div>
                    </td>
                    <td className="num px-3 py-2.5 text-right text-[12px] text-ink">{number(group.pods)}</td>
                    <td className="num px-3 py-2.5 text-right text-[11.5px] text-slate-600">{number(group.nodes)}</td>
                    <td className="px-3 py-2.5">
                      <div className="flex items-center gap-2">
                        <UtilBar value={group.cpuUtilPct} width={100} />
                        <span className="text-[10px] text-faint">{number(group.cpuRequestCores, 1)} cores req</span>
                      </div>
                    </td>
                    <td className="px-3 py-2.5">
                      <div className="flex items-center gap-2">
                        <UtilBar value={group.memoryUtilPct} width={100} />
                        <span className="text-[10px] text-faint">{number(group.memoryRequestGb, 1)} GB req</span>
                      </div>
                    </td>
                    <td className="num px-3 py-2.5 text-right text-[12px] text-ink">{money(group.monthlyCost)}</td>
                    <td className="num px-3 py-2.5 text-right text-[12px] font-semibold text-amber-700">
                      {money(group.wastedMonthlyCost)}
                    </td>
                    <td className="px-3 py-2.5 text-right">
                      {group.idlePods > 0 ? (
                        <Badge tone="amber">{group.idlePods} idle</Badge>
                      ) : (
                        <span className="text-[11px] text-faint">—</span>
                      )}
                    </td>
                    <td className="px-2 py-2.5 text-right">
                      <ChevronRight className="h-3.5 w-3.5 text-slate-300" />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="border-t border-line px-4 py-2.5 text-[10.5px] text-muted">
          Cost is attributed from each pod's reserved share of its node ({summary?.monthlyNodeCost ? money(summary.monthlyNodeCost) : '—'} of
          node capacity in scope). Utilisation is average usage divided by the pod's own requests, so a low number means the
          request — not the workload — is oversized.
        </div>
      </Card>

      <Card>
        <CardHeader
          title="Node utilisation and idle reasons"
          subtitle="Every node in scope, why its capacity is idle and what to change. Empty and reserved-but-unused nodes are the fastest wins."
          actions={
            <div className="flex flex-wrap items-center gap-2">
              <Badge tone="slate">{number(nodeData?.total ?? 0)} nodes</Badge>
              <Badge tone="amber">{number(nodeData?.idleNodes ?? 0)} with idle capacity</Badge>
              <Badge tone="red">{number(nodeData?.emptyNodes ?? 0)} empty</Badge>
              <Badge tone="blue">{money(nodeData?.wastedMonthlyCost ?? 0)} / month</Badge>
            </div>
          }
        />
        {!nodeData || nodeData.items.length === 0 ? (
          <EmptyState
            icon={Server}
            title="No nodes in scope"
            description="Adjust the project or environment filter to see node capacity."
          />
        ) : (
          <div className="mt-3 overflow-x-auto px-1 pb-2">
            <table className="w-full min-w-[1080px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Node</th>
                  <th className="px-3 py-2">Machine</th>
                  <th className="px-3 py-2 text-right">Pods</th>
                  <th className="px-3 py-2">CPU</th>
                  <th className="px-3 py-2">Memory</th>
                  <th className="px-3 py-2">Requested</th>
                  <th className="px-3 py-2">Idle reason</th>
                  <th className="px-3 py-2 text-right">Cost</th>
                  <th className="px-3 py-2 text-right">Waste</th>
                </tr>
              </thead>
              <tbody>
                {nodeData.items.map((node) => (
                  <tr
                    key={node.id}
                    data-testid={`gke-node-${node.name}`}
                    onClick={() => setNodeDrill(node)}
                    className="cursor-pointer border-t border-line/70 hover:bg-slate-50/60"
                  >
                    <td className="max-w-[260px] px-3 py-2.5">
                      <div className="truncate font-mono text-[11px] text-ink">{node.name}</div>
                      <div className="mt-0.5 flex flex-wrap items-center gap-1.5">
                        <Badge tone={statusTone(node.environment)}>{environmentLabel(node.environment)}</Badge>
                        <span className="truncate text-[10px] text-faint">
                          {node.nodePool} · {node.cluster}
                        </span>
                      </div>
                    </td>
                    <td className="px-3 py-2.5 text-[11.5px] text-slate-600">{node.machineType || '—'}</td>
                    <td className="num px-3 py-2.5 text-right text-[11.5px] text-slate-600">{number(node.pods)}</td>
                    <td className="px-3 py-2.5">
                      <UtilBar value={node.cpuUtilPct} width={92} />
                    </td>
                    <td className="px-3 py-2.5">
                      <UtilBar value={node.memoryUtilPct} width={92} />
                    </td>
                    <td className="num px-3 py-2.5 text-[11.5px] text-slate-600">{percent(node.requestPct)}</td>
                    <td className="max-w-[240px] px-3 py-2.5">
                      <Badge tone={reasonTone(node.idleReason)}>{reasonLabel(node.idleReason)}</Badge>
                      {node.idleDetail ? (
                        <div className="mt-0.5 line-clamp-1 text-[10px] text-faint" title={node.idleDetail}>
                          {node.idleDetail}
                        </div>
                      ) : null}
                    </td>
                    <td className="num px-3 py-2.5 text-right text-[11.5px] text-ink">{money(node.monthlyCost)}</td>
                    <td className="num px-3 py-2.5 text-right text-[11.5px] font-semibold text-amber-700">
                      {money(node.wastedMonthlyCost)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="border-t border-line px-4 py-2.5 text-[10.5px] text-muted">
          Utilisation is measured against allocatable capacity, so system-reserved capacity does not look like waste.
          "Requested" is the share of allocatable capacity reserved by pod requests; a high requested share with low
          utilisation means the requests should be lowered, not the nodes removed.
        </div>
      </Card>

      <Drawer
        open={Boolean(drill)}
        onClose={() => setDrill(null)}
        width="max-w-[720px]"
        title={drill?.title ?? 'Pods'}
        subtitle={drill?.subtitle}
      >
        {pods.isLoading && !pods.data ? (
          <LoadingPanel label="Loading pods" height={220} />
        ) : pods.data && pods.data.items.length > 0 ? (
          <div className="space-y-2">
            {pods.data.items.map((pod) => (
              <PodRow key={pod.id} pod={pod} />
            ))}
          </div>
        ) : (
          <EmptyState icon={Boxes} title="No pods in this slice" description="Widen the filter and try again." />
        )}
      </Drawer>

      <Drawer
        open={Boolean(nodeDrill)}
        onClose={() => setNodeDrill(null)}
        title={nodeDrill?.name ?? 'Node'}
        subtitle={nodeDrill ? `${nodeDrill.machineType || 'machine unknown'} · ${nodeDrill.nodePool} · ${nodeDrill.cluster}` : undefined}
      >
        {nodeDrill ? <NodeDetail node={nodeDrill} /> : null}
      </Drawer>
    </div>
  );
}

function PodRow({ pod }: { pod: GkePod }) {
  return (
    <div className="rounded-lg border border-line px-3 py-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="min-w-0">
          <div className="truncate font-mono text-[11.5px] font-medium text-ink">{pod.name}</div>
          <div className="mt-0.5 flex flex-wrap items-center gap-1.5 text-[10px] text-faint">
            <span>{pod.namespace}</span>
            <span>·</span>
            <span>{pod.node}</span>
            <span>·</span>
            <span>{pod.containers} container{pod.containers === 1 ? '' : 's'}</span>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {pod.status === 'IDLE' ? <Badge tone="amber">Idle</Badge> : <Badge tone="green">Running</Badge>}
          <span className="num text-[11.5px] font-semibold text-ink">{money(pod.monthlyCost)}</span>
        </div>
      </div>
      <div className="mt-2 grid gap-2 sm:grid-cols-2">
        <div className="flex items-center gap-2">
          <span className="w-10 text-[10px] uppercase tracking-[0.08em] text-faint">CPU</span>
          <UtilBar value={pod.cpuUtilPct} width={110} />
          <span className="num text-[10.5px] text-slate-600">
            {number(pod.cpuCores, 2)} / {number(pod.cpuRequestCores, 2)} cores
          </span>
        </div>
        <div className="flex items-center gap-2">
          <span className="w-10 text-[10px] uppercase tracking-[0.08em] text-faint">Mem</span>
          <UtilBar value={pod.memoryUtilPct} width={110} />
          <span className="num text-[10.5px] text-slate-600">
            {number(pod.memoryGb, 2)} / {number(pod.memoryRequestGb, 2)} GB
          </span>
        </div>
      </div>
      <div className="mt-2 flex flex-wrap items-center justify-between gap-2 border-t border-line/70 pt-2 text-[10.5px]">
        <span className="text-muted">
          {pod.finding ?? 'Requests match observed usage'}
        </span>
        <span className="text-amber-700">{money(pod.wastedMonthlyCost)} waste / month</span>
      </div>
      {pod.recommendation ? (
        <div className="mt-1 text-[10.5px] text-slate-600">{pod.recommendation}</div>
      ) : null}
    </div>
  );
}

function NodeDetail({ node }: { node: GkeNode }) {
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-2">
        <Badge tone={reasonTone(node.idleReason)}>{reasonLabel(node.idleReason)}</Badge>
        <Badge tone={statusTone(node.environment)}>{environmentLabel(node.environment)}</Badge>
        {node.zone ? <Badge tone="slate">{node.zone}</Badge> : null}
      </div>

      <div className="grid gap-2 sm:grid-cols-2">
        <div className="rounded-lg border border-line px-3 py-2">
          <div className="text-[10px] uppercase tracking-[0.08em] text-faint">CPU</div>
          <div className="num mt-0.5 text-[13px] font-semibold text-ink">
            {number(node.cpuCores, 2)} / {number(node.allocatableCpuCores, 2)} cores
          </div>
          <div className="mt-1 text-[10.5px] text-muted">
            {percent(node.cpuUtilPct)} used · {number(node.cpuRequestCores, 2)} cores requested
          </div>
        </div>
        <div className="rounded-lg border border-line px-3 py-2">
          <div className="text-[10px] uppercase tracking-[0.08em] text-faint">Memory</div>
          <div className="num mt-0.5 text-[13px] font-semibold text-ink">
            {number(node.memoryGb, 1)} / {number(node.allocatableMemoryGb, 1)} GB
          </div>
          <div className="mt-1 text-[10.5px] text-muted">
            {percent(node.memoryUtilPct)} used · {number(node.memoryRequestGb, 1)} GB requested
          </div>
        </div>
        <div className="rounded-lg border border-line px-3 py-2">
          <div className="text-[10px] uppercase tracking-[0.08em] text-faint">Pods scheduled</div>
          <div className="num mt-0.5 text-[13px] font-semibold text-ink">{number(node.pods)}</div>
          <div className="mt-1 text-[10.5px] text-muted">{percent(node.requestPct)} of allocatable reserved</div>
        </div>
        <div className="rounded-lg border border-line px-3 py-2">
          <div className="text-[10px] uppercase tracking-[0.08em] text-faint">Monthly cost</div>
          <div className="num mt-0.5 text-[13px] font-semibold text-ink">{money(node.monthlyCost)}</div>
          <div className="mt-1 text-[10.5px] text-amber-700">{money(node.wastedMonthlyCost)} reclaimable</div>
        </div>
      </div>

      <div className="rounded-lg border border-line bg-slate-50/70 px-3 py-2.5">
        <div className="text-[10px] font-semibold uppercase tracking-[0.08em] text-faint">Why is it idle?</div>
        <div className="mt-1 text-[11.5px] text-ink">{node.idleDetail ?? 'Utilisation is healthy; no capacity is stranded.'}</div>
        {node.recommendation ? (
          <div className="mt-1.5 text-[11px] text-slate-600">{node.recommendation}</div>
        ) : null}
      </div>
    </div>
  );
}
