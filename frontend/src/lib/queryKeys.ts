/**
 * Central registry of React Query cache keys. Keeping them in one place makes
 * invalidation and refetching predictable across pages.
 */
export const queryKeys = {
  meta: ['meta'] as const,
  dataSource: ['data-source'] as const,
  overview: (params: string) => ['overview', params] as const,
  series: (params: string) => ['series', params] as const,
  table: (params: string) => ['table', params] as const,
  records: (params: string) => ['records', params] as const,
  recommendations: (params: string) => ['recommendations', params] as const,
  resources: (params: string) => ['resources', params] as const,
  resourceFootprint: (params: string) => ['resource-footprint', params] as const,
  resourceFootprintDetails: (params: string) => ['resource-footprint-details', params] as const,
  anomalies: (params: string) => ['anomalies', params] as const,
  budgets: (month?: string) => ['budgets', month ?? 'current'] as const,
  pricing: ['pricing'] as const,
  gkeOverview: (params: string) => ['gke-overview', params] as const,
  gkePods: (params: string) => ['gke-pods', params] as const,
  gkeNodes: (params: string) => ['gke-nodes', params] as const,
  gkeStatus: ['gke-status'] as const,
};
