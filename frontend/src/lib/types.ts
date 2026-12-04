export interface Project {
  id: string;
  name: string;
  environment: string;
  owner: string;
  costCenter: string;
}

export interface DeploymentRegion {
  id: string;
  name: string;
  role: string;
}

export interface Meta {
  currency: string;
  minDate: string;
  maxDate: string;
  lineItems: number;
  projects: Project[];
  environments: string[];
  usecases: string[];
  services: string[];
  skus: string[];
  regions: string[];
  zones: string[];
  pricingModels: string[];
  deploymentRegions: DeploymentRegion[];
  availableMonths: string[];
}

export interface DataSourceStatus {
  source: string;
  configuredSource: string;
  enabled: boolean;
  lastRefreshed: string | null;
  lastAttempt: string | null;
  lineItems: number;
  lastError: string | null;
  durationMs: number;
  refreshIntervalSeconds: number;
}

export interface FilterState {
  from: string;
  to: string;
  projects: string[];
  envs: string[];
  q: string;
}

export interface Slice {
  key: string;
  label: string;
  cost: number;
  share: number;
  changePct: number;
}

export interface TrendPoint {
  date: string;
  cost: number;
  budget: number | null;
}

export interface MonthlyPoint {
  period: string;
  cost: number;
}

export interface Kpi {
  totalCost: number;
  previousCost: number;
  changePct: number;
  avgDaily: number;
  monthToDate: number;
  projectedMonthEnd: number;
  scopedMonthlyBudget: number;
  budgetUtilizationPct: number;
  savingsPotential: number;
  openRecommendations: number;
  idleResources: number;
  committedCoveragePct: number;
  anomalyCount: number;
  days: number;
}

export interface Overview {
  from: string;
  to: string;
  kpis: Kpi;
  trend: TrendPoint[];
  byService: Slice[];
  byEnvironment: Slice[];
  byProject: Slice[];
  byRegion: Slice[];
  byPricingModel: Slice[];
  byUsecase: Slice[];
  monthlyTrend: MonthlyPoint[];
  anomalies: Anomaly[];
  recommendations: Recommendation[];
}

export interface SeriesPoint {
  period: string;
  cost: number;
}

export interface SeriesGroup {
  key: string;
  label: string;
  parts: Record<string, string>;
  total: number;
  share: number;
  changePct: number;
  points: SeriesPoint[];
}

export interface SeriesResult {
  granularity: string;
  periods: string[];
  groups: SeriesGroup[];
  grandTotal: number;
  lineCount: number;
}

export interface TableRow {
  key: string;
  label: string;
  cost: number;
  share: number;
  previousCost: number;
  changePct: number;
  avgDaily: number;
  lineItems: number;
  spark: number[];
}

export interface CostRecord {
  date: string;
  projectId: string;
  projectName: string;
  environment: string;
  usecase: string;
  service: string;
  sku: string;
  region: string;
  zone: string;
  pricingModel: string;
  usage: number;
  unit: string;
  unitPrice: number;
  grossCost: number;
  credits: number;
  cost: number;
}

export interface RecordsPage {
  items: CostRecord[];
  total: number;
  page: number;
  size: number;
  totalCost: number;
  sort: string;
}

export interface Evidence {
  label: string;
  value: string;
}

export interface Recommendation {
  id: string;
  ruleId: string;
  title: string;
  description: string;
  category: string;
  service: string;
  projectId: string;
  projectName: string;
  environment: string;
  region: string;
  resourceName: string;
  monthlyCost: number;
  monthlySavings: number;
  effort: string;
  risk: string;
  confidence: number;
  status: string;
  action: string;
  evidence: Evidence[];
  detectedAt: string;
}

export interface CategoryBreakdown {
  category: string;
  count: number;
  monthlySavings: number;
}

export interface RecommendationSummary {
  openMonthlySavings: number;
  acceptedMonthlySavings: number;
  implementedMonthlySavings: number;
  annualizedOpenSavings: number;
  total: number;
  openCount: number;
  acceptedCount: number;
  dismissedCount: number;
  implementedCount: number;
  byCategory: CategoryBreakdown[];
}

export interface RecommendationsResponse {
  summary: RecommendationSummary;
  items: Recommendation[];
}

export interface Resource {
  id: string;
  name: string;
  type: string;
  projectId: string;
  projectName: string;
  environment: string;
  usecase: string;
  region: string;
  zone: string;
  status: string;
  cpuPct: number | null;
  memoryPct: number | null;
  diskUsedPct: number | null;
  lastActiveDays: number | null;
  monthlyCost: number;
  machineType: string;
  finding: string;
  recommendation: string;
  potentialSavings: number;
  ruleId: string;
}

export interface ResourceSummary {
  total: number;
  idle: number;
  underutilised: number;
  withFindings: number;
  monthlyCost: number;
  potentialSavings: number;
}

export interface ResourcesResponse {
  summary: ResourceSummary;
  items: Resource[];
}

export interface ResourceFootprint {
  service: string;
  resourceType: string;
  projectId: string;
  projectName: string;
  environment: string;
  region: string;
  resourceCount: number;
  sizeGb: number;
  vCpu: number;
  dailyIngestGb: number;
}

export interface ServiceFootprint {
  service: string;
  resourceType: string;
  resources: number;
  sizeGb: number;
  sharePct: number;
  vCpu: number;
  dailyIngestGb: number;
  projects: number;
}

export interface FootprintSummary {
  source: string;
  asOf: string;
  windowDays: number;
  services: number;
  resources: number;
  totalSizeGb: number;
  totalVCpu: number;
  totalDailyIngestGb: number;
}

export interface ResourceFootprintResponse {
  summary: FootprintSummary;
  services: ServiceFootprint[];
  items: ResourceFootprint[];
}

export interface ResourceDetail {
  id: string;
  name: string;
  service: string;
  resourceType: string;
  projectId: string;
  projectName: string;
  environment: string;
  usecase: string;
  region: string;
  zone: string;
  status: string;
  machineType: string;
  vCpu: number | null;
  memoryGb: number | null;
  sizeGb: number | null;
  dailyIngestGb: number | null;
  retentionDays: number | null;
  accessPct: number | null;
  monthlyCost: number;
  potentialSavings: number;
  labels: Record<string, string>;
}

export interface ResourceDetailResponse {
  service: string;
  summary: {
    resources: number;
    sizeGb: number;
    monthlyCost: number;
    vCpu: number;
  };
  labels: Record<string, string[]>;
  items: ResourceDetail[];
}

export interface Anomaly {
  id: string;
  date: string;
  projectId: string;
  projectName: string;
  environment: string;
  service: string;
  expected: number;
  actual: number;
  delta: number;
  deltaPct: number;
  severity: string;
  likelyCause: string;
}

export interface AnomalySummary {
  total: number;
  high: number;
  medium: number;
  low: number;
  totalDelta: number;
}

export interface AnomaliesResponse {
  items: Anomaly[];
  summary: AnomalySummary;
}

export interface Budget {
  month: string;
  projectId: string;
  projectName: string;
  environment: string;
  budget: number;
  actual: number;
  forecast: number;
  utilizationPct: number;
  status: string;
}

export interface BudgetsResponse {
  month: string;
  totalBudget: number;
  totalActual: number;
  totalForecast: number;
  items: Budget[];
  months: string[];
}

export interface PricingRate {
  sku: string;
  unit: string;
  euWest2: number;
  euWest1: number;
  notes: string;
}

export interface PricingService {
  service: string;
  category: string;
  billingModel: string;
  commitment: string;
  rates: PricingRate[];
  optimizations: string[];
}

export interface PricingModel {
  id: string;
  name: string;
  summary: string;
  bestFor: string;
  caveat: string;
}

export interface PricingRegion {
  id: string;
  name: string;
  role: string;
  description: string;
}

export interface PricingCatalog {
  currency: string;
  asOf: string;
  disclaimer: string;
  regions: PricingRegion[];
  models: PricingModel[];
  services: PricingService[];
}

export interface GkeSummary {
  source: string;
  capturedAt: string;
  nextScanAt: string | null;
  scanIntervalSeconds: number;
  windowMinutes: number;
  pods: number;
  nodes: number;
  clusters: number;
  namespaces: number;
  idleNodes: number;
  idlePods: number;
  overProvisionedPods: number;
  avgCpuUtilPct: number;
  avgMemoryUtilPct: number;
  requestedCpuUtilPct: number;
  requestedMemoryUtilPct: number;
  monthlyNodeCost: number;
  monthlyPodCost: number;
  wastedMonthlyCost: number;
  topWasteUsecase: string;
  topWasteUsecaseMonthlyCost: number;
}

export interface GkeGroup {
  key: string;
  label: string;
  environment: string;
  usecase: string;
  projectId: string;
  projectName: string;
  cluster: string;
  namespace: string;
  pods: number;
  nodes: number;
  idlePods: number;
  cpuCores: number;
  memoryGb: number;
  cpuRequestCores: number;
  memoryRequestGb: number;
  cpuUtilPct: number;
  memoryUtilPct: number;
  monthlyCost: number;
  wastedMonthlyCost: number;
}

export interface GkeOverviewResponse {
  summary: GkeSummary;
  dimension: string;
  groups: GkeGroup[];
}

export interface GkePod {
  id: string;
  name: string;
  namespace: string;
  cluster: string;
  node: string;
  nodePool: string;
  projectId: string;
  projectName: string;
  environment: string;
  usecase: string;
  workload: string;
  containers: number;
  cpuCores: number;
  memoryGb: number;
  cpuRequestCores: number;
  memoryRequestGb: number;
  cpuUtilPct: number;
  memoryUtilPct: number;
  monthlyCost: number;
  wastedMonthlyCost: number;
  status: string;
  finding: string | null;
  recommendation: string | null;
}

export interface GkePodsResponse {
  total: number;
  items: GkePod[];
}

export interface GkeNode {
  id: string;
  name: string;
  cluster: string;
  nodePool: string;
  projectId: string;
  projectName: string;
  environment: string;
  zone: string;
  machineType: string;
  pods: number;
  allocatableCpuCores: number;
  allocatableMemoryGb: number;
  cpuCores: number;
  memoryGb: number;
  cpuRequestCores: number;
  memoryRequestGb: number;
  cpuUtilPct: number;
  memoryUtilPct: number;
  requestPct: number;
  monthlyCost: number;
  wastedMonthlyCost: number;
  idleReason: string;
  idleDetail: string | null;
  recommendation: string | null;
}

export interface GkeNodesResponse {
  total: number;
  idleNodes: number;
  emptyNodes: number;
  wastedMonthlyCost: number;
  items: GkeNode[];
}

export interface GkeStatus {
  source: string;
  configuredSource: string;
  enabled: boolean;
  lastScan: string | null;
  lastAttempt: string | null;
  lastError: string | null;
  durationMs: number;
  scanIntervalSeconds: number;
  windowMinutes: number;
  pods: number;
  nodes: number;
}
