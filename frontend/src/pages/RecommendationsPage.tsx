import { useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  BadgeCheck,
  CheckCircle2,
  ChevronRight,
  Lightbulb,
  PiggyBank,
  ShieldAlert,
  Sparkles,
  Target,
  Wrench,
} from 'lucide-react';
import { updateRecommendation, useRecommendations } from '../lib/api';
import { useFilters } from '../lib/filters';
import { environmentLabel, humanize, money, percent, relativeDays } from '../lib/format';
import type { Recommendation } from '../lib/types';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  EmptyState,
  KpiCard,
  LoadingPanel,
  PageHeader,
  Progress,
  Segmented,
  statusTone,
} from '../components/ui';
import { Select } from '../components/Select';
import { Drawer } from '../components/Drawer';

const STATUS_TABS = [
  { value: 'open', label: 'Open' },
  { value: 'accepted', label: 'Accepted' },
  { value: 'implemented', label: 'Implemented' },
  { value: 'dismissed', label: 'Dismissed' },
  { value: 'all', label: 'All' },
];

export default function RecommendationsPage() {
  const { meta } = useFilters();
  const queryClient = useQueryClient();
  const [status, setStatus] = useState('open');
  const [category, setCategory] = useState('all');
  const [project, setProject] = useState('all');
  const [environment, setEnvironment] = useState('all');
  const [sort, setSort] = useState('savings');
  const [selected, setSelected] = useState<Recommendation | null>(null);

  const params = useMemo(() => {
    const query = new URLSearchParams();
    if (status !== 'all') {
      query.set('status', status);
    }
    if (category !== 'all') {
      query.set('category', category);
    }
    if (project !== 'all') {
      query.set('project', project);
    }
    if (environment !== 'all') {
      query.set('env', environment);
    }
    query.set('sort', sort);
    return query;
  }, [status, category, project, environment, sort]);

  const recommendations = useRecommendations(params);
  const summary = recommendations.data?.summary;
  const items = recommendations.data?.items ?? [];

  const mutation = useMutation({
    mutationFn: ({ id, nextStatus }: { id: string; nextStatus: string }) =>
      updateRecommendation(id, nextStatus),
    onSuccess: (updated) => {
      setSelected(updated);
      void queryClient.invalidateQueries({ queryKey: ['recommendations'] });
      void queryClient.invalidateQueries({ queryKey: ['overview'] });
    },
  });

  const categoryOptions = useMemo(
    () => [
      { value: 'all', label: 'All categories' },
      ...(summary?.byCategory ?? []).map((item) => ({ value: item.category, label: item.category })),
    ],
    [summary],
  );

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Optimise"
        title="Recommendations"
        description="Every opportunity is backed by utilisation evidence, an estimated saving and an explicit effort and risk assessment. Accepting a recommendation never trades away end-user experience."
        actions={
          <span className="inline-flex items-center gap-1.5 rounded-lg border border-emerald-100 bg-emerald-50 px-2.5 py-1.5 text-[11px] font-medium text-emerald-700">
            <Sparkles className="h-3.5 w-3.5" />
            {summary?.openCount ?? 0} open · {money(summary?.openMonthlySavings ?? 0)}/mo
          </span>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <KpiCard
          label="Open pipeline"
          value={money(summary?.openMonthlySavings ?? 0)}
          icon={Lightbulb}
          accent="blue"
          footer={<span className="text-[11.5px] text-muted">{summary?.openCount ?? 0} opportunities awaiting review</span>}
        />
        <KpiCard
          label="Annualised upside"
          value={money(summary?.annualizedOpenSavings ?? 0)}
          icon={PiggyBank}
          accent="green"
          footer={<span className="text-[11.5px] text-muted">If every open item is implemented</span>}
        />
        <KpiCard
          label="Accepted plan"
          value={money(summary?.acceptedMonthlySavings ?? 0)}
          icon={CheckCircle2}
          accent="violet"
          footer={<span className="text-[11.5px] text-muted">{summary?.acceptedCount ?? 0} approved for delivery</span>}
        />
        <KpiCard
          label="Realised run-rate"
          value={money(summary?.implementedMonthlySavings ?? 0)}
          icon={BadgeCheck}
          accent="slate"
          footer={<span className="text-[11.5px] text-muted">{summary?.implementedCount ?? 0} changes already live</span>}
        />
      </div>

      <div className="grid gap-4 xl:grid-cols-3">
        <div className="space-y-4 xl:col-span-2">
          <Card>
            <CardHeader
              title="Opportunities"
              subtitle="Filter the backlog, then open an item for evidence and the exact change"
              actions={<Badge tone="slate">{items.length} shown</Badge>}
            />
            <div className="flex flex-wrap items-center gap-2 border-t border-line px-4 py-2.5">
              <Segmented
                value={status}
                onChange={(value) => setStatus(value)}
                options={STATUS_TABS.map((tab) => ({ value: tab.value, label: tab.label }))}
              />
              <Select value={category} onChange={setCategory} options={categoryOptions} className="w-[150px]" />
              <Select
                value={project}
                onChange={setProject}
                options={[
                  { value: 'all', label: 'All projects' },
                  ...meta.projects.map((item) => ({ value: item.id, label: item.name })),
                ]}
                className="w-[180px]"
              />
              <Select
                value={environment}
                onChange={setEnvironment}
                options={[
                  { value: 'all', label: 'All environments' },
                  ...meta.environments.map((item) => ({ value: item, label: environmentLabel(item) })),
                ]}
                className="w-[150px]"
              />
              <div className="ml-auto">
                <Select
                  value={sort}
                  onChange={setSort}
                  options={[
                    { value: 'savings', label: 'Highest saving' },
                    { value: 'confidence', label: 'Highest confidence' },
                    { value: 'recent', label: 'Most recent' },
                    { value: 'effort', label: 'Lowest effort' },
                  ]}
                  className="w-[160px]"
                />
              </div>
            </div>

            {recommendations.isLoading && !recommendations.data ? (
              <div className="p-4">
                <LoadingPanel height={300} label="Scoring opportunities" />
              </div>
            ) : items.length === 0 ? (
              <EmptyState
                icon={Target}
                title="No recommendations in this view"
                description="Switch status to All, or clear the category and project filters."
              />
            ) : (
              <div className="divide-y divide-line">
                {items.map((recommendation) => (
                  <button
                    key={recommendation.id}
                    type="button"
                    onClick={() => setSelected(recommendation)}
                    className="flex w-full items-start gap-3 px-4 py-3 text-left transition-colors hover:bg-slate-50/70"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <Badge tone="blue">{recommendation.category}</Badge>
                        <Badge tone={statusTone(recommendation.status)}>{recommendation.status}</Badge>
                        <span className="text-[10px] text-faint">{recommendation.id}</span>
                      </div>
                      <div className="mt-1 text-[12.5px] font-medium leading-snug text-ink">
                        {recommendation.title}
                      </div>
                      <div className="mt-0.5 line-clamp-1 text-[11px] text-muted">{recommendation.description}</div>
                      <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-[10.5px] text-faint">
                        <span>{recommendation.projectName}</span>
                        <span className="text-slate-300">·</span>
                        <span>{environmentLabel(recommendation.environment)}</span>
                        <span className="text-slate-300">·</span>
                        <span>{recommendation.service}</span>
                        {recommendation.resourceName ? (
                          <>
                            <span className="text-slate-300">·</span>
                            <span className="max-w-[240px] truncate">{recommendation.resourceName}</span>
                          </>
                        ) : null}
                      </div>
                    </div>
                    <div className="shrink-0 text-right">
                      <div className="num text-[13px] font-semibold text-emerald-600">
                        {money(recommendation.monthlySavings)}
                        <span className="text-[10px] font-normal text-muted">/mo</span>
                      </div>
                      <div className="num text-[10px] text-muted">
                        {money(recommendation.monthlySavings * 12)}/yr
                      </div>
                      <div className="mt-1 flex items-center justify-end gap-1">
                        <Badge tone={recommendation.risk === 'high' ? 'red' : recommendation.risk === 'medium' ? 'amber' : 'green'}>
                          {recommendation.risk} risk
                        </Badge>
                        <Badge tone="slate">{recommendation.effort} effort</Badge>
                      </div>
                    </div>
                    <ChevronRight className="mt-6 h-4 w-4 shrink-0 text-slate-300" />
                  </button>
                ))}
              </div>
            )}
          </Card>
        </div>

        <div className="space-y-4">
          <Card>
            <CardHeader title="Savings by category" subtitle="Open pipeline only" />
            <div className="space-y-3 p-4">
              {(summary?.byCategory ?? []).map((item) => {
                const max = summary?.byCategory[0]?.monthlySavings || 1;
                return (
                  <div key={item.category}>
                    <div className="mb-1 flex items-center justify-between text-[11.5px]">
                      <span className="text-slate-600">{item.category}</span>
                      <span className="num font-medium text-ink">{money(item.monthlySavings)}</span>
                    </div>
                    <Progress value={(item.monthlySavings / max) * 100} tone="green" />
                    <div className="mt-0.5 text-[10px] text-faint">{item.count} opportunities</div>
                  </div>
                );
              })}
            </div>
          </Card>

          <Card>
            <CardHeader title="Immediate wins" subtitle="Highest saving, lowest effort" />
            <div className="divide-y divide-line">
              {[...items]
                .sort((a, b) => {
                  const effortScore = (value: string) => (value === 'low' ? 0 : value === 'medium' ? 1 : 2);
                  return effortScore(a.effort) - effortScore(b.effort) || b.monthlySavings - a.monthlySavings;
                })
                .slice(0, 3)
                .map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setSelected(item)}
                    className="flex w-full items-center gap-2 px-4 py-2.5 text-left hover:bg-slate-50"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-[11.5px] font-medium text-ink">{item.title}</div>
                      <div className="text-[10px] text-muted">
                        {item.projectName} · {item.effort} effort
                      </div>
                    </div>
                    <span className="num shrink-0 text-[11.5px] font-semibold text-emerald-600">
                      {money(item.monthlySavings)}
                    </span>
                  </button>
                ))}
            </div>
          </Card>

          <Card>
            <CardHeader title="Guardrails" subtitle="How we protect the customer experience" />
            <div className="space-y-3 p-4 text-[11.5px] text-slate-600">
              <Guardrail icon={ShieldAlert} title="No blind downsizing">
                Right-sizing is only proposed when p95 utilisation stays below 60% after the change.
              </Guardrail>
              <Guardrail icon={Wrench} title="Disposable environments first">
                Scheduling and shutdowns target staging, dev and test before production.
              </Guardrail>
              <Guardrail icon={Target} title="Commit the floor, not the peak">
                Commitments cover the stable baseline; burst capacity stays on-demand or Spot.
              </Guardrail>
            </div>
          </Card>
        </div>
      </div>

      <Drawer
        open={!!selected}
        onClose={() => setSelected(null)}
        title={selected?.title ?? ''}
        subtitle={
          selected
            ? `${selected.category} · ${selected.projectName} · ${environmentLabel(selected.environment)} · detected ${relativeDays(selected.detectedAt, meta.maxDate)}`
            : undefined
        }
        footer={
          selected ? (
            <div className="flex flex-wrap items-center gap-2">
              <Button
                variant="success"
                onClick={() => mutation.mutate({ id: selected.id, nextStatus: 'accepted' })}
                disabled={mutation.isPending || selected.status === 'accepted'}
              >
                <CheckCircle2 className="h-3.5 w-3.5" />
                Accept
              </Button>
              <Button
                variant="primary"
                onClick={() => mutation.mutate({ id: selected.id, nextStatus: 'implemented' })}
                disabled={mutation.isPending || selected.status === 'implemented'}
              >
                <BadgeCheck className="h-3.5 w-3.5" />
                Mark implemented
              </Button>
              <Button
                variant="ghost"
                onClick={() => mutation.mutate({ id: selected.id, nextStatus: 'dismissed' })}
                disabled={mutation.isPending || selected.status === 'dismissed'}
              >
                Dismiss
              </Button>
              <span className="ml-auto text-[10.5px] text-muted">Status: {selected.status}</span>
            </div>
          ) : null
        }
      >
        {selected ? (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-1.5">
              <Badge tone="blue">{selected.category}</Badge>
              <Badge tone={statusTone(selected.status)}>{selected.status}</Badge>
              <Badge tone={selected.risk === 'high' ? 'red' : selected.risk === 'medium' ? 'amber' : 'green'}>
                {selected.risk} risk
              </Badge>
              <Badge tone="slate">{selected.effort} effort</Badge>
              <Badge tone="violet">{Math.round(selected.confidence * 100)}% confidence</Badge>
            </div>

            <div className="rounded-xl border border-emerald-100 bg-emerald-50/60 p-4">
              <div className="flex items-end justify-between">
                <div>
                  <div className="text-[9.5px] font-semibold uppercase tracking-[0.1em] text-emerald-700">
                    Estimated saving
                  </div>
                  <div className="num mt-1 text-[26px] font-semibold leading-none text-emerald-800">
                    {money(selected.monthlySavings)}
                    <span className="ml-1 text-[11px] font-normal text-emerald-700">/ month</span>
                  </div>
                </div>
                <div className="text-right">
                  <div className="text-[9.5px] font-semibold uppercase tracking-[0.1em] text-emerald-700">
                    Annualised
                  </div>
                  <div className="num mt-1 text-[14px] font-semibold text-emerald-800">
                    {money(selected.monthlySavings * 12)}
                  </div>
                </div>
              </div>
              <div className="mt-3 grid grid-cols-2 gap-3 border-t border-emerald-200/70 pt-3 text-[11px] text-emerald-800">
                <div>
                  <span className="text-emerald-700/80">Current monthly cost</span>
                  <div className="num font-semibold">{money(selected.monthlyCost)}</div>
                </div>
                <div>
                  <span className="text-emerald-700/80">Saving as % of cost</span>
                  <div className="num font-semibold">
                    {selected.monthlyCost > 0 ? percent((selected.monthlySavings / selected.monthlyCost) * 100) : '—'}
                  </div>
                </div>
              </div>
            </div>

            <div>
              <div className="mb-1.5 text-[10px] font-semibold uppercase tracking-[0.1em] text-muted">
                Why this appears
              </div>
              <p className="text-[12px] leading-relaxed text-slate-600">{selected.description}</p>
            </div>

            <div className="rounded-lg border border-blue-100 bg-blue-50/60 p-3">
              <div className="text-[9.5px] font-semibold uppercase tracking-[0.1em] text-blue-700">
                Recommended action
              </div>
              <div className="mt-1 text-[12px] font-medium text-blue-900">{selected.action}</div>
            </div>

            <div>
              <div className="mb-1.5 text-[10px] font-semibold uppercase tracking-[0.1em] text-muted">
                Evidence
              </div>
              <div className="grid grid-cols-2 gap-2">
                {selected.evidence.map((item) => (
                  <div key={item.label} className="rounded-lg border border-line bg-slate-50/60 px-2.5 py-2">
                    <div className="text-[9.5px] uppercase tracking-[0.06em] text-faint">{item.label}</div>
                    <div className="num mt-0.5 text-[11.5px] font-medium text-ink">{item.value}</div>
                  </div>
                ))}
              </div>
            </div>

            <div>
              <div className="mb-1.5 text-[10px] font-semibold uppercase tracking-[0.1em] text-muted">
                Scope
              </div>
              <div className="space-y-1.5 rounded-lg border border-line p-3 text-[11.5px]">
                <ScopeRow label="Project" value={`${selected.projectName} (${selected.projectId})`} />
                <ScopeRow label="Environment" value={environmentLabel(selected.environment)} />
                <ScopeRow label="Service" value={selected.service} />
                <ScopeRow label="Region" value={selected.region} />
                <ScopeRow label="Resource" value={selected.resourceName || '—'} />
                <ScopeRow label="Rule" value={humanize(selected.ruleId)} />
                <ScopeRow label="Detected" value={selected.detectedAt} />
              </div>
            </div>
          </div>
        ) : null}
      </Drawer>
    </div>
  );
}

function Guardrail({
  icon: Icon,
  title,
  children,
}: {
  icon: typeof ShieldAlert;
  title: string;
  children: ReactNode;
}) {
  return (
    <div className="flex gap-2.5">
      <span className="mt-0.5 grid h-6 w-6 shrink-0 place-items-center rounded-md bg-slate-100 text-slate-500">
        <Icon className="h-3.5 w-3.5" />
      </span>
      <div>
        <div className="text-[11.5px] font-medium text-ink">{title}</div>
        <div className="text-[10.5px] leading-relaxed text-muted">{children}</div>
      </div>
    </div>
  );
}

function ScopeRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-start justify-between gap-3">
      <span className="shrink-0 text-[10.5px] text-muted">{label}</span>
      <span className="min-w-0 break-words text-right text-[11px] font-medium text-ink">{value}</span>
    </div>
  );
}
