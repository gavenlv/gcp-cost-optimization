import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { NavLink, useLocation } from 'react-router-dom';
import clsx from 'clsx';
import {
  BarChart3,
  Boxes,
  HardDrive,
  LayoutDashboard,
  Lightbulb,
  Menu,
  RefreshCw,
  Search,
  Server,
  ShieldCheck,
  Tags,
  TrendingUp,
  X,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { refreshDataSource, useDataSource, useRecommendations } from '../lib/api';
import { useFilters } from '../lib/filters';
import { dateLabel } from '../lib/format';
import { GlobalFilterBar } from './Filters';

interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
  badge?: number | null;
}

const pageTitles: Record<string, string> = {
  '/overview': 'Overview',
  '/explorer': 'Cost explorer',
  '/trends': 'Trends',
  '/recommendations': 'Recommendations',
  '/resources': 'Resource efficiency',
  '/inventory': 'Resource inventory',
  '/kubernetes': 'Kubernetes efficiency',
  '/governance': 'Budgets & anomalies',
  '/pricing': 'Pricing models',
};

export function AppShell({ children }: { children: ReactNode }) {
  const { meta } = useFilters();
  const location = useLocation();
  const [mobileOpen, setMobileOpen] = useState(false);
  const recommendations = useRecommendations(new URLSearchParams({ status: 'open', sort: 'savings' }));
  const openCount = recommendations.data?.summary.openCount ?? null;

  const dataSource = useDataSource();
  const queryClient = useQueryClient();
  const refresh = useMutation({
    mutationFn: refreshDataSource,
    onSuccess: () => queryClient.invalidateQueries(),
  });

  const source = dataSource.data;
  const isLive = source?.source === 'bigquery' && !source?.lastError;
  const isStale = source?.configuredSource === 'bigquery' && Boolean(source?.lastError);
  const sourceLabel = !source
    ? 'Connecting'
    : source.source === 'bigquery'
      ? isStale
        ? 'BigQuery stale'
        : 'BigQuery live'
      : isStale
        ? 'BigQuery unavailable'
        : 'Synthetic dataset';
  const refreshedAt = source?.lastRefreshed
    ? new Date(source.lastRefreshed).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
    : '—';
  const intervalMinutes = Math.max(1, Math.round((source?.refreshIntervalSeconds ?? 300) / 60));

  useEffect(() => {
    setMobileOpen(false);
    window.scrollTo({ top: 0, behavior: 'instant' });
  }, [location.pathname]);

  const groups: { label: string; items: NavItem[] }[] = [
    {
      label: 'Monitor',
      items: [
        { to: '/overview', label: 'Overview', icon: LayoutDashboard },
        { to: '/explorer', label: 'Cost explorer', icon: Search },
        { to: '/trends', label: 'Trends', icon: TrendingUp },
        { to: '/inventory', label: 'Resource inventory', icon: HardDrive },
      ],
    },
    {
      label: 'Optimise',
      items: [
        { to: '/recommendations', label: 'Recommendations', icon: Lightbulb, badge: openCount },
        { to: '/resources', label: 'Resource efficiency', icon: Server },
        { to: '/kubernetes', label: 'Kubernetes efficiency', icon: Boxes },
      ],
    },
    {
      label: 'Govern',
      items: [{ to: '/governance', label: 'Budgets & anomalies', icon: ShieldCheck }],
    },
    {
      label: 'Reference',
      items: [{ to: '/pricing', label: 'Pricing models', icon: Tags }],
    },
  ];

  const primary = meta.deploymentRegions.find((region) => region.role === 'Primary');
  const dr = meta.deploymentRegions.find((region) => region.role !== 'Primary');

  return (
    <div className="min-h-screen bg-canvas">
      <aside
        className={clsx(
          'fixed inset-y-0 left-0 z-50 flex w-[236px] flex-col bg-nav transition-transform duration-200 lg:translate-x-0',
          mobileOpen ? 'translate-x-0' : '-translate-x-full',
        )}
      >
        <div className="flex items-center justify-between px-4 pb-3 pt-4">
          <div className="flex items-center gap-2.5">
            <span className="grid h-8 w-8 place-items-center rounded-lg bg-gradient-to-br from-blue-500 via-blue-600 to-cyan-500 text-white shadow-[0_8px_20px_-8px_rgba(37,99,235,0.8)]">
              <BarChart3 className="h-4 w-4" strokeWidth={2.1} />
            </span>
            <div>
              <div className="text-[13px] font-semibold tracking-tight text-white">FinOps</div>
              <div className="text-[9.5px] uppercase tracking-[0.13em] text-slate-500">GCP control plane</div>
            </div>
          </div>
          <button
            type="button"
            onClick={() => setMobileOpen(false)}
            className="rounded-md p-1 text-slate-400 hover:bg-white/10 hover:text-white lg:hidden"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="mx-3 mb-2 rounded-lg border border-white/[0.08] bg-white/[0.04] px-2.5 py-2">
          <div className="flex items-center justify-between">
            <span className="text-[10px] font-semibold uppercase tracking-[0.1em] text-slate-500">
              Organisation
            </span>
            <span className="rounded bg-emerald-400/10 px-1.5 py-0.5 text-[9px] font-semibold text-emerald-300">
              EUR
            </span>
          </div>
          <div className="mt-0.5 truncate text-[12px] font-medium text-slate-200">ecom-platform</div>
          <div className="text-[10px] text-slate-500">
            {meta.projects.length} projects · {meta.environments.length} environments
          </div>
        </div>

        <nav className="flex-1 overflow-y-auto px-2 pb-3 scroll-area">
          {groups.map((group) => (
            <div key={group.label}>
              <div className="px-2 pb-1 pt-3 text-[9px] font-semibold uppercase tracking-[0.15em] text-slate-600">
                {group.label}
              </div>
              <div className="space-y-0.5">
                {group.items.map((item) => (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    className={({ isActive }) =>
                      clsx(
                        'group relative flex items-center gap-2.5 rounded-lg px-2.5 py-[7px] text-[12px] font-medium transition-colors',
                        isActive
                          ? 'bg-white/[0.09] text-white'
                          : 'text-slate-400 hover:bg-white/[0.05] hover:text-slate-100',
                      )
                    }
                  >
                    {({ isActive }) => (
                      <>
                        <span
                          className={clsx(
                            'absolute left-0 top-1/2 h-4 w-[2px] -translate-y-1/2 rounded-full bg-blue-400 transition-opacity',
                            isActive ? 'opacity-100' : 'opacity-0',
                          )}
                        />
                        <item.icon
                          className={clsx(
                            'h-[15px] w-[15px] shrink-0 transition-colors',
                            isActive ? 'text-blue-300' : 'text-slate-500 group-hover:text-slate-300',
                          )}
                          strokeWidth={1.9}
                        />
                        <span className="truncate">{item.label}</span>
                        {item.badge ? (
                          <span className="ml-auto rounded bg-blue-500/15 px-1.5 py-0.5 text-[9.5px] font-semibold text-blue-300">
                            {item.badge}
                          </span>
                        ) : null}
                      </>
                    )}
                  </NavLink>
                ))}
              </div>
            </div>
          ))}
        </nav>

        <div className="mx-3 mb-3 rounded-lg border border-white/[0.08] bg-white/[0.04] p-2.5">
          <div className="flex items-center gap-1.5">
            <span
              className={clsx(
                'h-1.5 w-1.5 rounded-full',
                isLive
                  ? 'bg-emerald-400 shadow-[0_0_0_3px_rgba(52,211,153,0.12)]'
                  : isStale
                    ? 'bg-amber-400 shadow-[0_0_0_3px_rgba(251,191,36,0.12)]'
                    : 'bg-slate-500',
              )}
            />
            <span className="text-[9.5px] font-semibold uppercase tracking-[0.11em] text-slate-400">
              {sourceLabel}
            </span>
          </div>
          <div className="mt-2 space-y-1 text-[10.5px]">
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Primary</span>
              <span className="font-medium text-slate-200">{primary?.id ?? 'eu-west2'} · {primary?.name}</span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">DR</span>
              <span className="font-medium text-slate-300">{dr?.id ?? 'eu-west1'} · {dr?.name}</span>
            </div>
          </div>
          <div className="mt-2 border-t border-white/[0.06] pt-2 text-[9.5px] text-slate-500">
            <div>Data through {dateLabel(meta.maxDate)}</div>
            <div>
              Auto-refresh {intervalMinutes}m · last {refreshedAt}
            </div>
            {source?.lastError ? (
              <div className="mt-1 line-clamp-2 text-amber-300/90" title={source.lastError}>
                {source.lastError}
              </div>
            ) : null}
          </div>
        </div>
      </aside>

      {mobileOpen ? (
        <div
          className="fixed inset-0 z-40 bg-slate-950/40 backdrop-blur-[1px] lg:hidden"
          onClick={() => setMobileOpen(false)}
        />
      ) : null}

      <div className="lg:pl-[236px]">
        <header className="sticky top-0 z-30 border-b border-line bg-white/85 backdrop-blur-md">
          <div className="flex min-h-14 flex-wrap items-center gap-2 px-4 py-2 lg:px-6">
            <button
              type="button"
              onClick={() => setMobileOpen(true)}
              className="mr-0.5 grid h-8 w-8 place-items-center rounded-lg border border-line text-slate-600 hover:bg-slate-50 lg:hidden"
            >
              <Menu className="h-4 w-4" />
            </button>
            <div className="mr-1 hidden items-center gap-1.5 text-[11px] text-muted xl:flex">
              <span className="font-medium text-slate-500">FinOps</span>
              <span className="text-slate-300">/</span>
              <span className="font-medium text-ink">{pageTitles[location.pathname] ?? 'Workspace'}</span>
            </div>
            <GlobalFilterBar />
            <div className="ml-auto flex items-center gap-2">
              <button
                type="button"
                onClick={() => refresh.mutate()}
                disabled={refresh.isPending}
                title={source?.lastError ?? 'Pull the latest billing snapshot now'}
                className="inline-flex items-center gap-1.5 rounded-full border border-line bg-white px-2.5 py-1 text-[10.5px] font-medium text-slate-600 transition-colors hover:bg-slate-50 disabled:cursor-wait disabled:opacity-60"
              >
                <span
                  className={clsx(
                    'h-1.5 w-1.5 rounded-full',
                    isLive ? 'bg-emerald-500' : isStale ? 'bg-amber-500' : 'bg-slate-400',
                  )}
                />
                {sourceLabel}
                <span className="text-slate-300">·</span>
                {refreshedAt}
                <RefreshCw className={clsx('h-3 w-3 text-slate-400', refresh.isPending && 'animate-spin')} />
              </button>
              <div className="hidden h-8 w-8 place-items-center rounded-full bg-slate-900 text-[10px] font-semibold text-white sm:grid">
                FO
              </div>
            </div>
          </div>
        </header>

        <main className="mx-auto w-full max-w-[1560px] px-4 py-5 lg:px-6 lg:py-6">{children}</main>
      </div>
    </div>
  );
}
