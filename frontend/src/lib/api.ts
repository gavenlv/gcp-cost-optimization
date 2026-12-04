import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { API_BASE, LIVE_REFETCH_MS, buildParams, request } from './http';
import type { ExtraParams } from './http';
import { queryKeys } from './queryKeys';
import type {
  AnomaliesResponse,
  BudgetsResponse,
  DataSourceStatus,
  FilterState,
  GkeNodesResponse,
  GkeOverviewResponse,
  GkePodsResponse,
  GkeStatus,
  Meta,
  Overview,
  PricingCatalog,
  Recommendation,
  RecommendationsResponse,
  RecordsPage,
  ResourcesResponse,
  ResourceFootprintResponse,
  ResourceDetailResponse,
  SeriesResult,
  TableRow,
} from './types';

export { buildParams, exportUrl, request } from './http';
export type { ExtraParams } from './http';

export function useMeta() {
  return useQuery({
    queryKey: queryKeys.meta,
    queryFn: () => request<Meta>('/meta'),
    staleTime: 30_000,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useDataSource() {
  return useQuery({
    queryKey: queryKeys.dataSource,
    queryFn: () => request<DataSourceStatus>('/data-source'),
    refetchInterval: 20_000,
  });
}

export async function refreshDataSource(): Promise<DataSourceStatus> {
  const response = await fetch(`${API_BASE}/data-source/refresh`, { method: 'POST' });
  if (!response.ok) {
    throw new Error(`Could not refresh billing data (${response.status})`);
  }
  return (await response.json()) as DataSourceStatus;
}

export function useOverview(filter: FilterState) {
  const params = buildParams(filter);
  return useQuery({
    queryKey: queryKeys.overview(params.toString()),
    queryFn: () => request<Overview>('/overview', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useSeries(
  filter: FilterState,
  extra: ExtraParams,
  options: { groupBy: string[]; granularity: string; top?: number },
) {
  const params = buildParams(filter, {
    ...extra,
    groupBy: options.groupBy.length ? options.groupBy : ['service'],
    granularity: options.granularity,
    top: options.top ?? 8,
  });
  return useQuery({
    queryKey: queryKeys.series(params.toString()),
    queryFn: () => request<SeriesResult>('/costs/series', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useTable(filter: FilterState, extra: ExtraParams, dimension: string, limit = 25) {
  const params = buildParams(filter, { ...extra, dimension, limit });
  return useQuery({
    queryKey: queryKeys.table(params.toString()),
    queryFn: () => request<TableRow[]>('/costs/table', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useRecords(
  filter: FilterState,
  extra: ExtraParams,
  page: number,
  size: number,
  sort: string,
) {
  const params = buildParams(filter, { ...extra, page, size, sort });
  return useQuery({
    queryKey: queryKeys.records(params.toString()),
    queryFn: () => request<RecordsPage>('/costs/records', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useRecommendations(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.recommendations(params.toString()),
    queryFn: () => request<RecommendationsResponse>('/recommendations', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export async function updateRecommendation(id: string, status: string): Promise<Recommendation> {
  const response = await fetch(`${API_BASE}/recommendations/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ status }),
  });
  if (!response.ok) {
    throw new Error(`Could not update recommendation (${response.status})`);
  }
  return (await response.json()) as Recommendation;
}

export function useResources(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.resources(params.toString()),
    queryFn: () => request<ResourcesResponse>('/resources', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useResourceFootprint(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.resourceFootprint(params.toString()),
    queryFn: () => request<ResourceFootprintResponse>('/resources/footprint', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useResourceFootprintDetails(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.resourceFootprintDetails(params.toString()),
    queryFn: () => request<ResourceDetailResponse>('/resources/footprint/details', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useAnomalies(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.anomalies(params.toString()),
    queryFn: () => request<AnomaliesResponse>('/anomalies', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function useBudgets(month?: string) {
  const params = new URLSearchParams();
  if (month) {
    params.set('month', month);
  }
  return useQuery({
    queryKey: queryKeys.budgets(month),
    queryFn: () => request<BudgetsResponse>('/budgets', params),
    placeholderData: keepPreviousData,
    refetchInterval: LIVE_REFETCH_MS,
  });
}

export function usePricing() {
  return useQuery({
    queryKey: queryKeys.pricing,
    queryFn: () => request<PricingCatalog>('/pricing'),
    staleTime: Number.POSITIVE_INFINITY,
  });
}

export function useGkeOverview(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.gkeOverview(params.toString()),
    queryFn: () => request<GkeOverviewResponse>('/gke/overview', params),
    placeholderData: keepPreviousData,
  });
}

export function useGkePods(params: URLSearchParams, enabled = true) {
  return useQuery({
    queryKey: queryKeys.gkePods(params.toString()),
    queryFn: () => request<GkePodsResponse>('/gke/pods', params),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useGkeNodes(params: URLSearchParams) {
  return useQuery({
    queryKey: queryKeys.gkeNodes(params.toString()),
    queryFn: () => request<GkeNodesResponse>('/gke/nodes', params),
    placeholderData: keepPreviousData,
  });
}

export function useGkeStatus() {
  return useQuery({
    queryKey: queryKeys.gkeStatus,
    queryFn: () => request<GkeStatus>('/gke/status'),
    refetchInterval: 60_000,
  });
}

export async function refreshGkeScan(): Promise<GkeStatus> {
  const response = await fetch(`${API_BASE}/gke/refresh`, { method: 'POST' });
  if (!response.ok) {
    throw new Error(`Could not start the GKE scan (${response.status})`);
  }
  return (await response.json()) as GkeStatus;
}
