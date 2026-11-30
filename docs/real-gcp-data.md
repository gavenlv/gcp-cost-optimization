# Fetching real GCP cost and usage data

This note describes how to replace the bundled synthetic warehouse with live GCP data
without changing any API contract or screen. It covers what to export, how to model it in
BigQuery, how the Java 25 service should read it, and how to run it on GKE with Workload
Identity.

```
Cloud Billing detailed export ──► BigQuery (EU) ──► scheduled daily aggregate ──► /api/* (Java 25) ──► UI
Cloud Monitoring + Recommender ─► BigQuery snapshot ─┘
Cloud Asset Inventory ──────────► BigQuery snapshot ─┘
```

## 1. Which sources to use

| Source | What it gives you | Freshness | Used for |
| --- | --- | --- | --- |
| **Cloud Billing detailed usage cost export** | One row per service/SKU/resource/day, including credits, labels, region and zone | Updated several times a day; finalised around T+1 | Spend, trends, drilldown, CSV |
| **Cloud Billing pricing export** | List price per SKU and unit | Daily | Pricing screen, savings estimates |
| **Cloud Asset Inventory** | Every resource, labels, attached disks, reserved IPs | Minutes to hours | Resource inventory, idle detection |
| **Cloud Monitoring** | CPU, memory, disk and network utilisation time series | 1–5 minutes | Rightsizing evidence, p95 headroom |
| **Recommender API** | Google-generated rightsizing, idle and IAM findings | Daily | Cross-check of our rule engine |
| **Cloud Billing Budgets API** | Budget amounts, thresholds and alerts | Hourly | Governance screen |
| **GKE usage metering** | Per-cluster / namespace / workload cost and requests | Daily | Kubernetes cost split |

The billing export is the only mandatory source. Everything else improves the quality of the
recommendations but is not required for the cost explorer to work.

## 2. Enable the billing export (once per billing account)

1. In the Cloud Console go to **Billing → Billing export → BigQuery export**.
2. Create a dataset in the **EU multi-region**. Billing export supports `US` and `EU`
   multi-regions; it does not accept a single region such as `europe-west2`.
3. Enable **Detailed usage cost** (and **Pricing** if you want list prices).
4. Note the generated table name:

```
<project>.<dataset>.gcp_billing_export_v1_<BILLING_ACCOUNT_ID with dashes replaced by underscores>
```

There is no real-time feed. Expect the current day to keep changing for several hours and the
previous day to settle within roughly 24 hours. Use Cloud Billing Budgets or Pub/Sub alerts for
near-real-time spend notifications instead.

## 3. Normalise the export into one view

Labels are where `environment` and `usecase` come from. In the detailed export both
`project.labels` and `labels` are `ARRAY<STRUCT<key, value>>`, not maps.

```sql
CREATE OR REPLACE VIEW `PROJECT.finops.v_billing_normalized` AS
SELECT
  DATE(usage_start_time, 'Europe/London')                    AS usage_date,
  invoice.month                                              AS invoice_month,
  billing_account_id,
  project.id                                                 AS project_id,
  project.name                                               AS project_name,
  COALESCE((SELECT value FROM UNNEST(project.labels) WHERE key = 'environment'), 'unknown') AS environment,
  COALESCE((SELECT value FROM UNNEST(project.labels) WHERE key = 'usecase'),     'unknown') AS usecase,
  service.description                                        AS service,
  sku.description                                            AS sku,
  location.region                                            AS region,
  location.zone                                              AS zone,
  usage.amount                                               AS usage,
  usage.unit                                                 AS unit,
  cost                                                       AS gross_cost,
  (SELECT COALESCE(SUM(c.amount), 0) FROM UNNEST(credits) c) AS credits,
  cost + (SELECT COALESCE(SUM(c.amount), 0) FROM UNNEST(credits) c) AS net_cost,
  currency,
  cost_type,
  CASE
    WHEN EXISTS (SELECT 1 FROM UNNEST(credits) c WHERE c.type = 'SPOT') THEN 'spot'
    WHEN EXISTS (SELECT 1 FROM UNNEST(credits) c WHERE c.type LIKE 'COMMITTED_USAGE_DISCOUNT%') THEN 'commit-1y'
    WHEN EXISTS (SELECT 1 FROM UNNEST(credits) c WHERE c.type = 'SUSTAINED_USAGE_DISCOUNT') THEN 'sustained'
    ELSE 'on-demand'
  END                                                        AS pricing_model
FROM `PROJECT.billing_export.gcp_billing_export_v1_*`
WHERE cost_type IN ('regular', 'adjustment', 'rounding')
```

Notes:

- `cost` is the pre-credit amount; `credits` are negative. `net_cost = cost + SUM(credits)`.
- Exclude `tax` from spend if you report net of tax, and keep it available for invoice
  reconciliation. `cost_type` also includes `adjustment` and `rounding`.
- Commitment type cannot be distinguished between one and three years from the export alone;
  join the commitment inventory (Compute Engine `commitments` list) if you need that split.
- Project labels are the cheapest reliable way to attach `environment` and `usecase`. Enforce
  them with an organisation policy or a label-validator.

## 4. Materialise a daily aggregate

Querying the raw export on every page load scans far more bytes than necessary. Build one small
partitioned table and let the API read that.

```sql
CREATE OR REPLACE TABLE `PROJECT.finops.agg_daily`
PARTITION BY usage_date
CLUSTER BY project_id, service
AS
SELECT
  usage_date,
  project_id,
  project_name,
  environment,
  usecase,
  service,
  sku,
  region,
  zone,
  pricing_model,
  SUM(usage)      AS usage,
  ANY_VALUE(unit) AS unit,
  SUM(gross_cost) AS gross_cost,
  SUM(credits)    AS credits,
  SUM(net_cost)   AS net_cost,
  COUNT(*)        AS line_items
FROM `PROJECT.finops.v_billing_normalized`
GROUP BY ALL;
```

Schedule it daily (BigQuery **Scheduled queries**, 03:15 `Europe/London`) with
`WRITE_TRUNCATE` for the last two days and `WRITE_APPEND` for older partitions, or simply
rebuild the last 45 days each run. Weekly and monthly views are derived at query time:

```sql
DATE_TRUNC(usage_date, MONDAY) AS week_start
DATE_TRUNC(usage_date, MONTH)  AS month_start
```

## 5. How the API reads it

## 5. How the service pulls it (implemented)

The pull loop lives in `io.finops.billing`:

| Class | Role |
| --- | --- |
| `BigQueryBillingLoader` | Runs the aggregate query, maps rows to `CostRecord` and `Resource`, builds the project index |
| `BillingRefreshService` | Pulls immediately on startup (virtual thread), repeats on a schedule, serves the last good snapshot when a pull fails |
| `BillingProperties` | Binds `finops.billing.*` settings |
| `Dataset.apply` | Atomically swaps the snapshot, then budgets, anomalies, recommendations and filter options are rebuilt |

Configuration:

```yaml
finops:
  billing:
    source: bigquery                    # synthetic | bigquery
    refresh-interval-seconds: 300
    gcp:
      project-id: my-platform-project
      dataset: finops
      table: agg_daily
      resource-table: resource_snapshot # optional
      max-bytes-billed: 500000000
      lookback-days: 400
```

Equivalent environment variables: `FINOPS_BILLING_SOURCE`,
`FINOPS_BILLING_REFRESH_INTERVAL_SECONDS`, `FINOPS_BILLING_GCP_PROJECT_ID`,
`FINOPS_BILLING_GCP_DATASET`, `FINOPS_BILLING_GCP_TABLE`,
`FINOPS_BILLING_GCP_RESOURCE_TABLE`, `FINOPS_BILLING_GCP_MAX_BYTES_BILLED`,
`FINOPS_BILLING_GCP_LOOKBACK_DAYS`.

Lifecycle:

1. The warehouse is built with the synthetic dataset, so the UI is usable immediately.
2. When the source is `bigquery`, a virtual thread performs the first pull without blocking
   startup. Credential discovery and slow jobs therefore never delay the HTTP listener.
3. `@Scheduled` repeats the pull every `refresh-interval-seconds`.
4. A successful pull swaps the snapshot and rebuilds derived data. A failed pull keeps the
   previous snapshot and records the error in the status endpoint.
5. The UI polls `/api/data-source` every 20 seconds, all chart queries refetch every 60
   seconds, and the header button triggers `POST /api/data-source/refresh`.

SQL used for costs (the aggregate table is small, so the whole window is read):

```sql
SELECT usage_date, project_id, project_name, environment, usecase, service, sku,
       region, zone, pricing_model, usage, unit, gross_cost, credits, net_cost
FROM `PROJECT.finops.agg_daily`
WHERE usage_date BETWEEN @from AND @to
```

The job runs with `maximumBytesBilled` set from configuration, dates passed as named `DATE`
parameters, and the client uses Application Default Credentials (Workload Identity on GKE).
Because the snapshot is held in memory, interactive endpoints never scan BigQuery; the refresh
interval is the only freshness lever.

Operational endpoints:

| Method | Path | Result |
| --- | --- | --- |
| GET | `/api/data-source` | source, configured source, last refresh/attempt, line count, duration, last error |
| POST | `/api/data-source/refresh` | pulls immediately and returns the same status |

### Optional resource snapshot

Utilisation findings come from a table shaped like the `Resource` record. Create it from Cloud
Monitoring, Cloud Asset Inventory and the Recommender API:

```sql
CREATE TABLE `PROJECT.finops.resource_snapshot` (
  id STRING,
  name STRING,
  type STRING,
  project_id STRING,
  project_name STRING,
  environment STRING,
  usecase STRING,
  region STRING,
  zone STRING,
  status STRING,
  cpu_pct FLOAT64,
  memory_pct FLOAT64,
  disk_used_pct FLOAT64,
  last_active_days INT64,
  monthly_cost FLOAT64,
  machine_type STRING,
  finding STRING,
  recommendation STRING,
  potential_savings FLOAT64,
  rule_id STRING
);
```

If the table does not exist, the loader logs a single warning and the backlog falls back to the
billing-only aggregate recommendations; cost charts are unaffected.

### Resource footprint by service

`GET /api/resources/footprint` reports Compute Engine, Cloud Storage, Cloud SQL and Cloud
Logging capacity without any additional export. It reuses the usage quantities from the same
`agg_daily` pull over a trailing 30-day window:

| Service | Size source | Normalisation |
| --- | --- | --- |
| Compute Engine | `usage` where `unit = GB-month` (persistent disks and snapshots) | Median day × 30 |
| Cloud Storage | `usage` where `unit = GB-month` (Standard, Nearline, Coldline) | Median day × 30 |
| Cloud SQL | `usage` where `unit = GB-month` (SSD storage) | Median day × 30 |
| Cloud Logging | `usage` where `unit = GB-month` (log storage) and `unit = GiB` (ingest) | Median day × 30 for storage, median day for daily ingest |

Compute vCPU is the median daily `vCPU-hour` quantity divided by 24. Resource counts come from
`resource_snapshot`; when that table is empty the size is still reported and the count is zero.
The median day removes weekend dips and single-day billing spikes such as the anomaly events in
the synthetic dataset.

`GET /api/resources/footprint/details` drills into individual resources. It accepts `service`,
`project`, `env`, `name` (supports `*` and `?` wildcards), `label` (repeatable `key` or
`key=value`), `minCost`, `maxCost`, `sort` (`size`, `cost`, `name`, `project`, `service`) and
`direction`. Rows carry name, project, zone, machine type or retention, size, monthly run-rate,
savings and labels. Synthetic mode lists the full inventory; BigQuery mode lists the rows present
in `resource_snapshot` and derives sizes from the snapshot metadata.

Caching strategy is therefore different from a request-time query design:

| Data | Freshness |
| --- | --- |
| `/api/meta`, all cost and governance endpoints | In-memory snapshot, refreshed every `refresh-interval-seconds` |
| `/api/pricing` | Static reference, served from the bundled catalogue |
| Frontend charts | TanStack Query refetch every 60 seconds |

## 6. Utilisation, idle and rightsizing evidence

Cost data alone cannot tell whether a resource is wasted. Pull three additional signals:

**Cloud Monitoring** — 14-day p95 for each instance:

```
metric.type = "compute.googleapis.com/instance/cpu/utilization"
metric.type = "agent.googleapis.com/memory/percent_used"
metric.type = "agent.googleapis.com/disk/percent_used"
```

Use `projects.timeSeries.list` with `interval.startTime` 14 days back and
`aggregation.alignmentPeriod = 86400s`, `perSeriesAligner = ALIGN_PERCENTILE_95`. Store one row
per resource and day in `finops.resource_utilization` so rightsizing rules can run in SQL.

**Cloud Asset Inventory** — unattached disks and reserved IPs:

```sql
SELECT name, asset_type, resource.data.status
FROM `PROJECT.cloud_asset.compute_googleapis_com_Disk`
WHERE ARRAY_LENGTH(resource.data.users) = 0;

SELECT name, resource.data.status, resource.data.address
FROM `PROJECT.cloud_asset.compute_googleapis_com_Address`
WHERE resource.data.status = 'RESERVED';
```

**Recommender API** — Google's own findings, useful as a second opinion and for services we do
not model ourselves:

```bash
gcloud recommender recommendations list \
  --project=PROJECT --location=europe-west2 \
  --recommender=google.compute.instance.MachineTypeRecommender
```

Common recommender IDs: `google.compute.instance.MachineTypeRecommender`,
`google.compute.disk.IdleResourceRecommender`, `google.cloudsql.instance.IdleRecommender`,
`google.cloudsql.instance.OverprovisionedRecommender`.

Map each row into the existing `Recommendation` and `Resource` records. The UI already renders
`Evidence` label/value pairs, so add `p95 CPU`, `p95 memory`, `last active`, `current machine
type` and `proposed machine type` there.

## 7. IAM and Workload Identity (no JSON keys)

```bash
PROJECT=my-platform-project
GSA=finops-api@$PROJECT.iam.gserviceaccount.com
KSA_NAMESPACE=finops
KSA_NAME=finops-gcp-finops        # <release>-<chart> from the Helm chart

gcloud iam service-accounts create finops-api --project=$PROJECT \
  --display-name="FinOps control plane"

gcloud projects add-iam-policy-binding $PROJECT \
  --member="serviceAccount:$GSA" --role=roles/bigquery.jobUser
gcloud projects add-iam-policy-binding $PROJECT \
  --member="serviceAccount:$GSA" --role=roles/monitoring.viewer
gcloud projects add-iam-policy-binding $PROJECT \
  --member="serviceAccount:$GSA" --role=roles/recommender.viewer
gcloud projects add-iam-policy-binding $PROJECT \
  --member="serviceAccount:$GSA" --role=roles/cloudasset.viewer

bq add-iam-policy-binding --member="serviceAccount:$GSA" \
  --role=roles/bigquery.dataViewer $PROJECT:finops

gcloud iam service-accounts add-iam-policy-binding $GSA \
  --role=roles/iam.workloadIdentityUser \
  --member="serviceAccount:$PROJECT.svc.id.goog[$KSA_NAMESPACE/$KSA_NAME]"
```

The chart already supports the annotation:

```yaml
serviceAccount:
  annotations:
    iam.gke.io/gcp-service-account: finops-api@my-platform-project.iam.gserviceaccount.com
```

Enable Workload Identity on the cluster and node pool once. The container then receives
short-lived federated credentials; nothing secret is stored in Kubernetes.

## 8. Freshness, cost and governance

- **Latency.** Billing export is not streaming. Treat the last day as provisional and never
  page anyone from it. Use Budgets alerts for fast notification.
- **Query cost.** BigQuery on-demand is about €6.25 per TiB scanned in the EU. The daily
  aggregate is megabytes, so dashboard queries cost fractions of a cent. Set
  `maximum_bytes_billed` and require partition filters.
- **Data residency.** Keep the billing dataset in the EU multi-region. Billing rows contain no
  personal data, but project labels may; keep labels free of customer identifiers.
- **Reconciliation.** Compare `SUM(net_cost)` per invoice month with the invoice before
  publishing savings numbers. Handle tax, adjustments, rounding and currency consistently.
- **Access.** Give the runtime service account dataset-level read access, not project-wide
  BigQuery admin. Use column-level ACLs if labels contain sensitive values.

## 9. Rollout checklist

1. Enable the detailed billing export into an EU dataset.
2. Create `v_billing_normalized` and `agg_daily`; schedule the daily refresh.
3. Create the Google service account and bind Workload Identity to the chart's Kubernetes
   service account.
4. (Optional) Build `resource_snapshot` from Cloud Monitoring, Asset Inventory and Recommender.
5. Build and push the image, then deploy with the GKE values file:

```bash
docker build -t europe-west2-docker.pkg.dev/$PROJECT/finops/gcp-finops:1.0.0 .
docker push europe-west2-docker.pkg.dev/$PROJECT/finops/gcp-finops:1.0.0

helm upgrade --install finops ./helm/gcp-finops \
  -n finops --create-namespace \
  -f helm/gcp-finops/values-prod.yaml \
  --set image.repository=europe-west2-docker.pkg.dev/$PROJECT/finops/gcp-finops \
  --set image.tag=1.0.0 \
  --set env[0].name=FINOPS_BILLING_SOURCE --set env[0].value=bigquery \
  --set env[1].name=FINOPS_BILLING_GCP_PROJECT_ID --set env[1].value=$PROJECT \
  --set env[2].name=FINOPS_BILLING_GCP_DATASET --set env[2].value=finops \
  --set env[3].name=FINOPS_BILLING_REFRESH_INTERVAL_SECONDS --set env[3].value=300
```

6. Verify inside the cluster (the status should flip from `synthetic` to `bigquery`):

```bash
kubectl -n finops exec deploy/finops-gcp-finops -- \
  wget -qO- http://localhost:8080/api/data-source
```

7. Run in shadow mode for two weeks: compare real aggregates with the synthetic dataset for a
   closed month and review every recommendation before anyone acts on it.

## 10. Field mapping cheat-sheet

| API field | BigQuery source |
| --- | --- |
| `date` | `DATE(usage_start_time, 'Europe/London')` |
| `projectId` / `projectName` | `project.id` / `project.name` |
| `environment` | `project.labels['environment']` |
| `usecase` | `project.labels['usecase']` |
| `service` | `service.description` |
| `sku` | `sku.description` |
| `region` / `zone` | `location.region` / `location.zone` |
| `pricingModel` | credit `type` mapping (spot / commitment / sustained / on-demand) |
| `usage` / `unit` | `usage.amount` / `usage.unit` |
| `unitPrice` | `cost / usage.amount` or the pricing export |
| `grossCost` | `cost` |
| `credits` | `SUM(credits.amount)` |
| `cost` | `cost + SUM(credits.amount)` |

With this in place the API shape, the screens and the Helm deployment stay exactly as they are
today; only the data source changes.
