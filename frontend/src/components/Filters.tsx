import { useEffect, useMemo, useState } from 'react';
import { Building2, Layers, RotateCcw } from 'lucide-react';
import { useFilters } from '../lib/filters';
import { environmentLabel, humanize, modelLabel, regionLabel } from '../lib/format';
import { DateRangePicker, MultiSelect, SearchInput } from './Select';
import { Button } from './ui';

export function GlobalFilterBar() {
  const { meta, filter, setRange, setProjects, setEnvs, setSearch, reset } = useFilters();
  const [search, setSearchLocal] = useState(filter.q);

  useEffect(() => {
    setSearchLocal(filter.q);
  }, [filter.q]);

  useEffect(() => {
    if (search === filter.q) {
      return;
    }
    const timer = window.setTimeout(() => setSearch(search), 320);
    return () => window.clearTimeout(timer);
  }, [search, filter.q, setSearch]);

  const projects = useMemo(
    () => meta.projects.map((project) => ({ value: project.id, label: project.name })),
    [meta.projects],
  );

  const environments = useMemo(
    () => meta.environments.map((env) => ({ value: env, label: environmentLabel(env) })),
    [meta.environments],
  );

  return (
    <div className="flex flex-wrap items-center gap-2">
      <DateRangePicker from={filter.from} to={filter.to} min={meta.minDate} max={meta.maxDate} onChange={setRange} />
      <MultiSelect
        options={projects}
        selected={filter.projects}
        onChange={setProjects}
        placeholder="All projects"
        icon={Building2}
        searchable
        align="left"
      />
      <MultiSelect
        options={environments}
        selected={filter.envs}
        onChange={setEnvs}
        placeholder="All environments"
        icon={Layers}
        align="left"
      />
      <SearchInput
        value={search}
        onChange={setSearchLocal}
        placeholder="Search services, SKUs, zones"
        className="w-[200px]"
      />
      <Button variant="ghost" size="sm" onClick={reset} title="Reset filters">
        <RotateCcw className="h-3.5 w-3.5" />
        Reset
      </Button>
    </div>
  );
}

export interface DimensionItem {
  key: string;
  label: string;
  options: string[];
  selected: string[];
  onChange: (values: string[]) => void;
}

export function DimensionFilters({ items }: { items: DimensionItem[] }) {
  return (
    <div className="flex flex-wrap items-center gap-2">
      {items.map((item) => (
        <MultiSelect
          key={item.key}
          options={item.options.map((value) => ({
            value,
            label:
              item.key === 'usecase'
                ? humanize(value)
                : item.key === 'region'
                  ? regionLabel(value)
                  : item.key === 'pricingModel'
                    ? modelLabel(value)
                    : value,
          }))}
          selected={item.selected}
          onChange={item.onChange}
          placeholder={`All ${item.label.toLowerCase()}`}
          searchable
        />
      ))}
    </div>
  );
}
