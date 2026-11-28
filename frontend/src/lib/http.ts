import type { FilterState } from './types';

export const API_BASE = import.meta.env.VITE_API_BASE ?? '/api';
export const LIVE_REFETCH_MS = 60_000;

type ExtraValue = string | number | boolean | string[] | undefined | null;
export type ExtraParams = Record<string, ExtraValue>;

/** Builds the full request URL, omitting an empty query string. */
export function apiUrl(path: string, params?: URLSearchParams): string {
  const query = params && params.size > 0 ? `?${params.toString()}` : '';
  return `${API_BASE}${path}${query}`;
}

/** Typed JSON transport shared by every query and mutation. */
export async function request<T>(path: string, params?: URLSearchParams): Promise<T> {
  const response = await fetch(apiUrl(path, params), { headers: { Accept: 'application/json' } });
  if (!response.ok) {
    throw new Error(`Request failed (${response.status}): ${path}`);
  }
  return (await response.json()) as T;
}

export function buildParams(filter: FilterState, extra?: ExtraParams): URLSearchParams {
  const params = new URLSearchParams();
  params.set('from', filter.from);
  params.set('to', filter.to);
  filter.projects.forEach((value) => params.append('project', value));
  filter.envs.forEach((value) => params.append('env', value));
  if (filter.q.trim()) {
    params.set('q', filter.q.trim());
  }
  if (extra) {
    for (const [key, value] of Object.entries(extra)) {
      if (value === undefined || value === null || value === '') {
        continue;
      }
      if (Array.isArray(value)) {
        value.filter(Boolean).forEach((item) => params.append(key, item));
      } else {
        params.set(key, String(value));
      }
    }
  }
  return params;
}

export function exportUrl(filter: FilterState, extra?: ExtraParams): string {
  return `${API_BASE}/costs/export.csv?${buildParams(filter, extra).toString()}`;
}
