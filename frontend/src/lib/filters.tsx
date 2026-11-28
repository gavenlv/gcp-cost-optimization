import { createContext, useCallback, useContext, useMemo } from 'react';
import type { ReactNode } from 'react';
import { useSearchParams } from 'react-router-dom';
import { format, parseISO, subDays } from 'date-fns';
import type { FilterState, Meta } from './types';

function defaultFrom(meta: Meta): string {
  return format(subDays(parseISO(meta.maxDate), 29), 'yyyy-MM-dd');
}

interface FilterContextValue {
  meta: Meta;
  filter: FilterState;
  setRange: (from: string, to: string) => void;
  setProjects: (projects: string[]) => void;
  setEnvs: (envs: string[]) => void;
  setSearch: (query: string) => void;
  reset: () => void;
}

const FilterContext = createContext<FilterContextValue | null>(null);

export function FilterProvider({ meta, children }: { meta: Meta; children: ReactNode }) {
  const [params, setParams] = useSearchParams();

  const filter = useMemo<FilterState>(
    () => ({
      from: params.get('from') || defaultFrom(meta),
      to: params.get('to') || meta.maxDate,
      projects: params.getAll('project'),
      envs: params.getAll('env'),
      q: params.get('q') || '',
    }),
    [params, meta],
  );

  const update = useCallback(
    (mutate: (next: URLSearchParams) => void) => {
      const next = new URLSearchParams(params);
      if (!next.get('from')) {
        next.set('from', filter.from);
      }
      if (!next.get('to')) {
        next.set('to', filter.to);
      }
      mutate(next);
      setParams(next, { replace: true });
    },
    [params, filter.from, filter.to, setParams],
  );

  const value = useMemo<FilterContextValue>(
    () => ({
      meta,
      filter,
      setRange: (from, to) =>
        update((next) => {
          next.set('from', from);
          next.set('to', to);
        }),
      setProjects: (projects) =>
        update((next) => {
          next.delete('project');
          projects.forEach((project) => next.append('project', project));
        }),
      setEnvs: (envs) =>
        update((next) => {
          next.delete('env');
          envs.forEach((env) => next.append('env', env));
        }),
      setSearch: (query) =>
        update((next) => {
          if (query.trim()) {
            next.set('q', query);
          } else {
            next.delete('q');
          }
        }),
      reset: () =>
        setParams(new URLSearchParams({ from: defaultFrom(meta), to: meta.maxDate }), {
          replace: true,
        }),
    }),
    [meta, filter, update, setParams],
  );

  return <FilterContext.Provider value={value}>{children}</FilterContext.Provider>;
}

export function useFilters(): FilterContextValue {
  const context = useContext(FilterContext);
  if (!context) {
    throw new Error('useFilters must be used inside FilterProvider');
  }
  return context;
}
