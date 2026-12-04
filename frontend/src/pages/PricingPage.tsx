import { useMemo, useState } from 'react';
import {
  Calculator,
  ChevronDown,
  Info,
  MapPin,
  Percent,
  ShieldCheck,
  Tags,
} from 'lucide-react';
import { usePricing } from '../lib/api';
import { useFilters } from '../lib/filters';
import { money, percent } from '../lib/format';
import {
  Badge,
  Card,
  CardHeader,
  EmptyState,
  LoadingPanel,
  PageHeader,
  Segmented,
} from '../components/ui';

function rateValue(value: number): string {
  if (!Number.isFinite(value)) {
    return '—';
  }
  if (value === 0) {
    return '—';
  }
  if (value < 0.01) {
    return `$${value.toFixed(6)}`;
  }
  if (value < 1) {
    return `$${value.toFixed(3)}`;
  }
  return `$${value.toFixed(2)}`;
}

export default function PricingPage() {
  const { meta } = useFilters();
  const pricing = usePricing();
  const catalog = pricing.data;
  const [openService, setOpenService] = useState<string | null>('Compute Engine');
  const [term, setTerm] = useState<'commit-1y' | 'commit-3y'>('commit-1y');
  const [spend, setSpend] = useState(18000);

  const discount = term === 'commit-1y' ? 0.37 : 0.55;
  const monthlySaving = Math.max(0, spend) * discount;
  const annualSaving = monthlySaving * 12;
  const committedRunRate = Math.max(0, spend) - monthlySaving;

  const primary = useMemo(
    () => catalog?.regions.find((region) => region.role === 'Primary'),
    [catalog],
  );
  const dr = useMemo(
    () => catalog?.regions.find((region) => region.role !== 'Primary' && region.role.toLowerCase().includes('dr')),
    [catalog],
  );

  if (pricing.isLoading && !catalog) {
    return (
      <div className="space-y-4">
        <PageHeader title="Pricing models" description="How every service on the bill is charged in eu-west2 and eu-west1." />
        <LoadingPanel height={420} label="Loading pricing reference" />
      </div>
    );
  }

  if (!catalog) {
    return (
      <div className="space-y-4">
        <PageHeader title="Pricing models" description="How every service on the bill is charged in eu-west2 and eu-west1." />
        <Card>
          <EmptyState icon={Info} title="Pricing reference unavailable" description="Retry once the API is reachable." />
        </Card>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <PageHeader
        eyebrow="Reference"
        title="Pricing models"
        description="The charging model, commitment mechanics and cost levers for every service that appears on our bill, with indicative list prices for the primary and DR regions."
        actions={
          <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-white px-2.5 py-1.5 text-[11px] text-slate-600">
            <Tags className="h-3.5 w-3.5 text-slate-500" />
            List prices as of {catalog.asOf} · {catalog.currency}
          </span>
        }
      />

      <div className="grid gap-4 md:grid-cols-2">
        {[primary, dr].filter(Boolean).map((region) => {
          const isPrimary = region!.role === 'Primary';
          return (
            <Card key={region!.id} className="p-4">
              <div className="flex items-start justify-between gap-3">
                <div className="flex items-center gap-2">
                  <span
                    className={`grid h-8 w-8 place-items-center rounded-lg ${
                      isPrimary ? 'bg-blue-50 text-blue-600' : 'bg-amber-50 text-amber-600'
                    }`}
                  >
                    <MapPin className="h-4 w-4" />
                  </span>
                  <div>
                    <div className="text-[13px] font-semibold text-ink">{region!.id}</div>
                    <div className="text-[10.5px] text-muted">
                      {region!.name} · {isPrimary ? 'production primary' : 'warm standby and backups'}
                    </div>
                  </div>
                </div>
                <Badge tone={isPrimary ? 'blue' : 'amber'}>{region!.role}</Badge>
              </div>
              <p className="mt-2.5 text-[11.5px] leading-relaxed text-slate-600">{region!.description}</p>
              {isPrimary ? (
                <div className="mt-3 flex flex-wrap gap-1.5">
                  <Badge tone="slate">All customer traffic</Badge>
                  <Badge tone="slate">Cloud SQL primary</Badge>
                  <Badge tone="slate">GKE data platform</Badge>
                </div>
              ) : (
                <div className="mt-3 flex flex-wrap gap-1.5">
                  <Badge tone="slate">SQL replica</Badge>
                  <Badge tone="slate">Backup buckets</Badge>
                  <Badge tone="slate">Warm standby</Badge>
                </div>
              )}
            </Card>
          );
        })}
      </div>

      <div className="grid gap-2 sm:grid-cols-2 xl:grid-cols-4">
        {catalog.regions
          .filter((region) => region.id !== primary?.id && region.id !== dr?.id)
          .map((region) => (
            <div key={region.id} className="rounded-lg border border-line bg-white px-3 py-2.5">
              <div className="flex items-center justify-between">
                <span className="text-[11.5px] font-medium text-ink">{region.id}</span>
                <Badge tone="slate">{region.role}</Badge>
              </div>
              <p className="mt-1 text-[10.5px] leading-relaxed text-muted">{region.description}</p>
            </div>
          ))}
      </div>

      <Card>
        <CardHeader
          title="Pricing models"
          subtitle="The same workload can be billed in very different ways — choose by demand shape, not by habit"
        />
        <div className="grid gap-2.5 p-4 sm:grid-cols-2 xl:grid-cols-3">
          {catalog.models.map((model) => (
            <div key={model.id} className="rounded-lg border border-line bg-white p-3">
              <div className="flex items-center justify-between gap-2">
                <span className="text-[12px] font-semibold text-ink">{model.name}</span>
                <Badge tone={model.id.startsWith('commit') ? 'green' : model.id === 'spot' ? 'amber' : 'slate'}>
                  {model.id}
                </Badge>
              </div>
              <p className="mt-1.5 text-[11px] leading-relaxed text-slate-600">{model.summary}</p>
              <div className="mt-2 space-y-1 text-[10.5px]">
                <div className="flex gap-1.5">
                  <span className="shrink-0 font-medium text-emerald-700">Best for</span>
                  <span className="text-muted">{model.bestFor}</span>
                </div>
                <div className="flex gap-1.5">
                  <span className="shrink-0 font-medium text-amber-700">Watch out</span>
                  <span className="text-muted">{model.caveat}</span>
                </div>
              </div>
            </div>
          ))}
        </div>
      </Card>

      <Card>
        <CardHeader
          title="Commitment calculator"
          subtitle="Estimate the impact of committing the steady-state floor. Percentages are blended Compute Engine list discounts."
          actions={<Calculator className="h-4 w-4 text-slate-400" />}
        />
        <div className="grid gap-5 p-4 lg:grid-cols-2">
          <div className="space-y-4">
            <div>
              <label className="mb-1 block text-[10.5px] font-semibold uppercase tracking-[0.1em] text-muted">
                Monthly eligible on-demand spend
              </label>
              <div className="relative">
                <span className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-[12px] text-slate-400">
                  $
                </span>
                <input
                  type="number"
                  min={0}
                  step={500}
                  value={spend}
                  onChange={(event) => setSpend(Number(event.target.value))}
                  className="focus-ring h-9 w-full rounded-lg border border-line bg-white pl-7 pr-3 text-[13px] num"
                />
              </div>
              <div className="mt-1 text-[10.5px] text-muted">
                Use the committed-use coverage gap on the overview as a starting point.
              </div>
            </div>
            <div>
              <label className="mb-1 block text-[10.5px] font-semibold uppercase tracking-[0.1em] text-muted">
                Commitment term
              </label>
              <Segmented
                value={term}
                onChange={setTerm}
                options={[
                  { value: 'commit-1y', label: '1 year · 37%' },
                  { value: 'commit-3y', label: '3 years · 55%' },
                ]}
              />
            </div>
            <div className="rounded-lg border border-line bg-slate-50/70 p-3 text-[11px] leading-relaxed text-muted">
              Commit only the floor that you are confident to run for the full term. Keep peak, seasonal and
              experiment capacity on-demand or Spot. Cloud SQL and GKE discounts differ by SKU.
            </div>
          </div>
          <div className="rounded-xl border border-emerald-100 bg-emerald-50/50 p-4">
            <div className="flex items-start justify-between">
              <div>
                <div className="text-[9.5px] font-semibold uppercase tracking-[0.1em] text-emerald-700">
                  Estimated saving
                </div>
                <div className="num mt-1 text-[30px] font-semibold leading-none text-emerald-800">
                  {money(monthlySaving)}
                  <span className="ml-1 text-[11px] font-normal text-emerald-700">/ month</span>
                </div>
                <div className="mt-1 text-[11px] text-emerald-700">
                  {money(annualSaving)} over 12 months · {percent(discount * 100, 0)} blended discount
                </div>
              </div>
              <span className="grid h-9 w-9 place-items-center rounded-lg bg-emerald-100 text-emerald-700">
                <Percent className="h-4 w-4" />
              </span>
            </div>
            <div className="mt-4 space-y-2">
              <div>
                <div className="mb-1 flex items-center justify-between text-[10.5px] text-emerald-800">
                  <span>Current on-demand run-rate</span>
                  <span className="num font-medium">{money(spend)}</span>
                </div>
                <div className="h-2 rounded-full bg-emerald-900/10">
                  <div className="h-full w-full rounded-full bg-emerald-900/25" />
                </div>
              </div>
              <div>
                <div className="mb-1 flex items-center justify-between text-[10.5px] text-emerald-800">
                  <span>Committed run-rate</span>
                  <span className="num font-medium">{money(committedRunRate)}</span>
                </div>
                <div className="h-2 rounded-full bg-emerald-900/10">
                  <div
                    className="h-full rounded-full bg-emerald-500"
                    style={{ width: `${Math.max(3, (1 - discount) * 100)}%` }}
                  />
                </div>
              </div>
            </div>
            <div className="mt-4 flex items-center gap-1.5 border-t border-emerald-200/70 pt-3 text-[10.5px] text-emerald-800">
              <ShieldCheck className="h-3.5 w-3.5" />
              Break-even is immediate on billing; the risk is under-utilisation of the term.
            </div>
          </div>
        </div>
      </Card>

      <Card>
        <CardHeader
          title="Service rate card"
          subtitle="Expand a service for billing mechanics, commitments, indicative rates and the levers that reduce it"
          actions={<Badge tone="slate">{catalog.services.length} services</Badge>}
        />
        <div>
          {catalog.services.map((service) => {
            const open = openService === service.service;
            return (
              <div key={service.service} className="border-t border-line first:border-t-0">
                <button
                  type="button"
                  onClick={() => setOpenService(open ? null : service.service)}
                  className="flex w-full items-start justify-between gap-4 px-4 py-3 text-left transition-colors hover:bg-slate-50/60"
                >
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="text-[12.5px] font-medium text-ink">{service.service}</span>
                      <Badge tone="slate">{service.category}</Badge>
                    </div>
                    <div className="mt-0.5 line-clamp-1 text-[11px] text-muted">{service.billingModel}</div>
                  </div>
                  <ChevronDown
                    className={`mt-1 h-4 w-4 shrink-0 text-slate-400 transition-transform ${open ? 'rotate-180' : ''}`}
                  />
                </button>
                {open ? (
                  <div className="space-y-3 px-4 pb-4">
                    <div className="grid gap-2 md:grid-cols-2">
                      <div className="rounded-lg border border-line bg-slate-50/70 p-3">
                        <div className="text-[9.5px] font-semibold uppercase tracking-[0.09em] text-muted">
                          Commitments
                        </div>
                        <div className="mt-1 text-[11px] leading-relaxed text-slate-600">{service.commitment}</div>
                      </div>
                      <div className="rounded-lg border border-line bg-slate-50/70 p-3">
                        <div className="text-[9.5px] font-semibold uppercase tracking-[0.09em] text-muted">
                          Cost levers
                        </div>
                        <div className="mt-1 flex flex-wrap gap-1">
                          {service.optimizations.map((item) => (
                            <Badge key={item} tone="green">
                              {item}
                            </Badge>
                          ))}
                        </div>
                      </div>
                    </div>
                    <div className="overflow-x-auto rounded-lg border border-line">
                      <table className="w-full min-w-[620px] border-collapse">
                        <thead>
                          <tr className="bg-slate-50 text-left text-[9.5px] font-semibold uppercase tracking-[0.07em] text-faint">
                            <th className="px-3 py-2">SKU</th>
                            <th className="px-3 py-2">Unit</th>
                            <th className="px-3 py-2 text-right">eu-west2 · London</th>
                            <th className="px-3 py-2 text-right">eu-west1 · Belgium</th>
                            <th className="px-3 py-2">Notes</th>
                          </tr>
                        </thead>
                        <tbody>
                          {service.rates.map((rate) => (
                            <tr key={`${service.service}-${rate.sku}`} className="border-t border-line/70">
                              <td className="px-3 py-2 text-[11.5px] text-ink">{rate.sku}</td>
                              <td className="px-3 py-2 text-[10.5px] text-muted">{rate.unit}</td>
                              <td className="num px-3 py-2 text-right text-[11.5px] font-medium text-ink">
                                {rateValue(rate.euWest2)}
                              </td>
                              <td className="num px-3 py-2 text-right text-[11.5px] text-slate-600">
                                {rateValue(rate.euWest1)}
                              </td>
                              <td className="px-3 py-2 text-[10.5px] text-muted">{rate.notes || '—'}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                ) : null}
              </div>
            );
          })}
        </div>
      </Card>

      <div className="rounded-lg border border-amber-200 bg-amber-50/60 px-4 py-3 text-[11px] leading-relaxed text-amber-900">
        <span className="font-semibold">Reference only.</span> {catalog.disclaimer}
      </div>

      <div className="text-[10.5px] text-faint">
        Data through {meta.maxDate}. eu-west2 (London) is the primary deployment; eu-west1 (Belgium) hosts the warm
        standby and backups. Belgium list prices are typically 4–7% lower. All amounts in {catalog.currency}.
      </div>
    </div>
  );
}
