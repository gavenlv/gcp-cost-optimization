import { useState } from 'react';
import { format, parseISO, subDays } from 'date-fns';
import { AlertTriangle, CalendarClock, ShieldCheck, TrendingDown, Wallet } from 'lucide-react';
import { useAnomalies, useBudgets } from '../lib/api';
import { useFilters } from '../lib/filters';
import { dateLabel, environmentLabel, money, number, percent, periodLabel } from '../lib/format';
import {
  Badge,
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

export default function GovernancePage() {
  const { filter, meta } = useFilters();
  const [month, setMonth] = useState('');
  const [severity, setSeverity] = useState('all');

  const budgets = useBudgets(month || undefined);

  const anomalyParams = new URLSearchParams();
  anomalyParams.set('from', format(subDays(parseISO(meta.maxDate), 89), 'yyyy-MM-dd'));
  anomalyParams.set('to', meta.maxDate);
  filter.projects.forEach((project) => anomalyParams.append('project', project));
  filter.envs.forEach((env) => anomalyParams.append('env', env));
  if (severity !== 'all') {
    anomalyParams.set('severity', severity);
  }
  const anomalies = useAnomalies(anomalyParams);

  const budgetData = budgets.data;
  const anomalyData = anomalies.data;
  const totalUtilization = budgetData && budgetData.totalBudget > 0
    ? (budgetData.totalForecast / budgetData.totalBudget) * 100
    : 0;
  const variance = (budgetData?.totalBudget ?? 0) - (budgetData?.totalForecast ?? 0);

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Govern"
        title="Budgets & anomalies"
        description="Monthly envelopes per project, burn-rate projection for the current month and every statistically significant cost deviation with its likely cause."
        actions={
          <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-white px-2.5 py-1.5 text-[11px] text-slate-600">
            <ShieldCheck className="h-3.5 w-3.5 text-emerald-600" />
            Guardrails enabled · 1.5× median · $120 floor
          </span>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <KpiCard
          label="Budget envelope"
          value={money(budgetData?.totalBudget ?? 0)}
          icon={Wallet}
          accent="blue"
          footer={
            <span className="text-[11.5px] text-muted">
              {budgetData ? periodLabel(budgetData.month, 'month') : 'Current month'} · {budgetData?.items.length ?? 0} projects
            </span>
          }
        />
        <KpiCard
          label="Forecast spend"
          value={money(budgetData?.totalForecast ?? 0)}
          icon={CalendarClock}
          accent={totalUtilization > 100 ? 'amber' : 'green'}
          footer={
            <Badge tone={totalUtilization > 100 ? 'red' : totalUtilization > 92 ? 'amber' : 'green'}>
              {percent(totalUtilization)} of envelope
            </Badge>
          }
        />
        <KpiCard
          label="Variance to budget"
          value={`${variance >= 0 ? '' : '−'}${money(Math.abs(variance))}`}
          icon={TrendingDown}
          accent={variance >= 0 ? 'green' : 'amber'}
          footer={<span className="text-[11.5px] text-muted">{variance >= 0 ? 'Headroom left this month' : 'Overspend if nothing changes'}</span>}
        />
        <KpiCard
          label="Anomaly impact"
          value={money(anomalyData?.summary.totalDelta ?? 0)}
          icon={AlertTriangle}
          accent="violet"
          footer={
            <span className="text-[11.5px] text-muted">
              {anomalyData?.summary.total ?? 0} events · last 90 days
            </span>
          }
        />
      </div>

      <Card>
        <CardHeader
          title="Monthly budget health"
          subtitle="Project envelopes are set at 104% of the trailing three-month run-rate"
          actions={
            <div className="flex items-center gap-2">
              <span className="text-[10.5px] text-muted">Month</span>
              <Select
                value={month || budgetData?.month || ''}
                onChange={setMonth}
                options={(budgetData?.months ?? []).map((value) => ({
                  value,
                  label: periodLabel(value, 'month'),
                }))}
                className="w-[140px]"
              />
            </div>
          }
        />
        {budgets.isLoading && !budgetData ? (
          <div className="p-4">
            <LoadingPanel height={260} label="Loading budgets" />
          </div>
        ) : budgetData ? (
          <div className="overflow-x-auto px-1 pb-2 pt-2">
            <table className="w-full min-w-[880px] border-collapse">
              <thead>
                <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                  <th className="px-3 py-2">Project</th>
                  <th className="px-3 py-2">Environment</th>
                  <th className="px-3 py-2 text-right">Budget</th>
                  <th className="px-3 py-2 text-right">Actual</th>
                  <th className="px-3 py-2 text-right">Forecast</th>
                  <th className="px-3 py-2">Utilisation</th>
                  <th className="px-3 py-2">Status</th>
                </tr>
              </thead>
              <tbody>
                {budgetData.items.map((budget) => (
                  <tr key={budget.projectId} className="border-t border-line/70 hover:bg-slate-50/60">
                    <td className="px-3 py-2">
                      <div className="text-[12px] font-medium text-ink">{budget.projectName}</div>
                      <div className="text-[10px] text-faint">{budget.projectId}</div>
                    </td>
                    <td className="px-3 py-2">
                      <Badge tone={statusTone(budget.environment)}>{environmentLabel(budget.environment)}</Badge>
                    </td>
                    <td className="num px-3 py-2 text-right text-[11.5px] text-slate-600">{money(budget.budget)}</td>
                    <td className="num px-3 py-2 text-right text-[11.5px] text-slate-600">{money(budget.actual)}</td>
                    <td className="num px-3 py-2 text-right text-[12px] font-medium text-ink">{money(budget.forecast)}</td>
                    <td className="px-3 py-2">
                      <div className="flex w-[180px] items-center gap-2">
                        <Progress
                          value={budget.utilizationPct}
                          tone={budget.status === 'over' ? 'red' : budget.status === 'at-risk' ? 'amber' : 'green'}
                          className="flex-1"
                        />
                        <span className="num w-12 text-right text-[10.5px] text-slate-600">
                          {percent(budget.utilizationPct)}
                        </span>
                      </div>
                    </td>
                    <td className="px-3 py-2">
                      <Badge tone={statusTone(budget.status)}>{budget.status}</Badge>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState title="No budget data" description="Budgets become available once a full month of billing exists." />
        )}
      </Card>

      <Card>
        <CardHeader
          title="Cost anomalies"
          subtitle={`Last 90 days · ${filter.projects.length ? 'selected projects' : 'all projects'} · deviations above 1.5× the trailing 28-day median`}
          actions={<Segmented value={severity} onChange={setSeverity} options={[
            { value: 'all', label: 'All' },
            { value: 'high', label: 'High' },
            { value: 'medium', label: 'Medium' },
            { value: 'low', label: 'Low' },
          ]} />}
        />
        {anomalies.isLoading && !anomalyData ? (
          <div className="p-4">
            <LoadingPanel height={260} label="Detecting anomalies" />
          </div>
        ) : anomalyData && anomalyData.items.length > 0 ? (
          <>
            <div className="flex flex-wrap gap-2 border-t border-line px-4 py-2.5">
              <Badge tone="red">High · {anomalyData.summary.high}</Badge>
              <Badge tone="amber">Medium · {anomalyData.summary.medium}</Badge>
              <Badge tone="slate">Low · {anomalyData.summary.low}</Badge>
              <span className="ml-auto text-[10.5px] text-muted">
                Total variance {money(anomalyData.summary.totalDelta)} over the window
              </span>
            </div>
            <div className="overflow-x-auto px-1 pb-2">
              <table className="w-full min-w-[960px] border-collapse">
                <thead>
                  <tr className="text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                    <th className="px-3 py-2">Date</th>
                    <th className="px-3 py-2">Project / env</th>
                    <th className="px-3 py-2">Service</th>
                    <th className="px-3 py-2 text-right">Expected</th>
                    <th className="px-3 py-2 text-right">Actual</th>
                    <th className="px-3 py-2 text-right">Variance</th>
                    <th className="px-3 py-2">Severity</th>
                    <th className="px-3 py-2">Likely cause</th>
                  </tr>
                </thead>
                <tbody>
                  {anomalyData.items.map((anomaly) => (
                    <tr key={anomaly.id} className="border-t border-line/70 hover:bg-slate-50/60">
                      <td className="num whitespace-nowrap px-3 py-2 text-[11.5px] text-slate-600">
                        {dateLabel(anomaly.date)}
                      </td>
                      <td className="px-3 py-2">
                        <div className="text-[11.5px] font-medium text-ink">{anomaly.projectName}</div>
                        <Badge tone={statusTone(anomaly.environment)} className="mt-0.5">
                          {environmentLabel(anomaly.environment)}
                        </Badge>
                      </td>
                      <td className="px-3 py-2 text-[11.5px] text-slate-700">{anomaly.service}</td>
                      <td className="num px-3 py-2 text-right text-[11px] text-muted">{money(anomaly.expected)}</td>
                      <td className="num px-3 py-2 text-right text-[11.5px] text-ink">{money(anomaly.actual)}</td>
                      <td className="px-3 py-2 text-right">
                        <div className="num text-[11.5px] font-semibold text-rose-600">+{money(anomaly.delta)}</div>
                        <div className="num text-[10px] text-muted">+{percent(anomaly.deltaPct)}</div>
                      </td>
                      <td className="px-3 py-2">
                        <Badge
                          tone={anomaly.severity === 'high' ? 'red' : anomaly.severity === 'medium' ? 'amber' : 'slate'}
                        >
                          {anomaly.severity}
                        </Badge>
                      </td>
                      <td className="max-w-[300px] px-3 py-2 text-[11px] text-slate-600">{anomaly.likelyCause}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        ) : (
          <EmptyState
            icon={ShieldCheck}
            title="No anomalies in the window"
            description="Daily spend stayed inside the expected band for every project and service."
          />
        )}
        <div className="border-t border-line px-4 py-2.5 text-[10.5px] text-muted">
          Detection compares each day against the median of the previous 28 days per project and service. Spikes below
          $120 or 1.5× the baseline are treated as noise. {number(meta.lineItems)} billing lines scanned.
        </div>
      </Card>

      <div className="text-[10.5px] text-faint">
        Data through {meta.maxDate}. Project filters apply to anomalies; budgets always cover every project for the
        selected month.
      </div>
    </div>
  );
}
