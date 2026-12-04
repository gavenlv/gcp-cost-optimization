# GCP FinOps Control Plane

A production-shaped control plane for monitoring and continuously reducing Google Cloud spend.
It is built for our topology: **eu-west2 (London) is the primary region, eu-west1 (Belgium) is the
warm-standby / DR site**, all amounts in USD and all UI copy in English.

The product answers four questions:

1. **Where is the money going?** — any slice of the bill, by project, environment, use case, service,
   SKU, region, zone or pricing model.
2. **How is it moving?** — weekly and monthly trends, heatmaps, movers and small multiples.
3. **What should we change?** — 68 ranked recommendations with evidence, effort, risk and savings.
4. **How is each service actually charged?** — a pricing reference with eu-west2 and eu-west1 list
   rates and a commitment calculator.

## Screens

| Route | Purpose |
| --- | --- |
| `/overview` | KPIs, daily/monthly spend trend, service mix, environment and region footprint, project budgets, anomalies, top opportunities |
| `/explorer` | Query builder, arbitrary group-by, day/week/month granularity, drilldown from project → environment → service → use case → SKU → region → zone → pricing model, raw line items, CSV export |
| `/trends` | Stacked bar/area composition, weekly/monthly heatmap, period-over-period movers, concentration, small multiples |
| `/recommendations` | Ranked optimisation backlog with an evidence drawer, accept / implement / dismiss workflow |
| `/resources` | Idle, unattached and under-utilised inventory with utilisation bars and savings |
| `/inventory` | Compute Engine, Cloud Storage, Cloud SQL and Cloud Logging footprint with size by service and project |
| `/kubernetes` | GKE pod and node telemetry: average CPU/memory per pod, waste by use case/environment, and why node capacity is idle |
| `/governance` | Monthly budget envelopes, burn-rate projection and anomaly investigation |
| `/pricing` | Charging model, commitment terms and rate card for 24 services, plus a commitment calculator |

## Architecture

```
┌──────────────────────────────┐        ┌─────────────────────────────────────┐
│ React 19 + Vite + Tailwind 4 │  /api  │ Java 25 · Spring Boot 4.2           │
│ TanStack Query · Recharts    │ ─────► │ Analytics · Rules · Anomaly engine  │
└──────────────────────────────┘        │ In-memory billing warehouse         │
                                        └─────────────────────────────────────┘
                                                     ▲
                                        Normalised GCP billing export
                                        (BigQuery Cloud Billing schema shape)
```

The backend is dependency-light: Spring MVC only. It loads a deterministic, seeded billing
warehouse shaped like a BigQuery Cloud Billing export — 69,536 daily line items across
8 projects, 24 services and 14 months — enriched with FinOps labels (`project`,
`environment`, `usecase`, `pricing_model`) and joined to a resource inventory. Swap the
`Dataset` component for a BigQuery/CSV loader and every endpoint keeps working.

## Stack

- **Backend** — Java 25 (`--release 25`), Spring Boot 4.2.0, Jackson 3, records and modern
  switch expressions throughout.
- **Frontend** — React 19, TypeScript 5.9, Vite 7, Tailwind CSS 4, Recharts 3,
  TanStack Query 5, React Router 7, Inter + JetBrains Mono (bundled via Fontsource).
- **Build** — the Vite production build writes directly into
  `backend/src/main/resources/static`, so `mvn package` produces one runnable jar that serves
  both the API and the UI.

## Run it

Prerequisites: **JDK 25**, Maven 3.9+, Node.js 20.19+ (22 LTS recommended).

### Production-style (single jar)

```bash
cd frontend
npm install
npm run build          # writes backend/src/main/resources/static

cd ../backend
mvn package
java -jar target/gcp-cost-optimization-1.0.0.jar
# → http://localhost:8080
```

Override the port with `--server.port=8090` if 8080 is taken.

### Development (hot reload)

```bash
# terminal 1
cd backend
mvn spring-boot:run

# terminal 2 — proxies /api to localhost:8080
cd frontend
npm install
npm run dev            # → http://localhost:5173
```

If the API runs elsewhere: `VITE_API_TARGET=http://localhost:8090 npm run dev`.

## Deploy to GKE with Helm

The chart lives in `helm/gcp-finops` and is deliberately stateless: the image serves the API and
the SPA, so scaling is a replica count.

```bash
PROJECT=my-platform-project
REGION=europe-west2

# 0. One-time Artifact Registry repository
gcloud artifacts repositories create finops \
  --repository-format=docker --location=$REGION --project=$PROJECT

# 1. Build and push the image
docker build -t $REGION-docker.pkg.dev/$PROJECT/finops/gcp-finops:1.0.0 .
docker push $REGION-docker.pkg.dev/$PROJECT/finops/gcp-finops:1.0.0

# 2. Point kubectl at the cluster
gcloud container clusters get-credentials finops-prod --region $REGION --project $PROJECT

# 3. Install or upgrade one environment
helm upgrade --install finops ./helm/gcp-finops \
  --namespace finops --create-namespace \
  -f helm/gcp-finops/values-prod.yaml \
  --set image.repository=$REGION-docker.pkg.dev/$PROJECT/finops/gcp-finops \
  --set image.tag=1.0.0
```

Environment overlays:

| Values file | Replicas | Autoscaling | Ingress host |
| --- | --- | --- | --- |
| `values-dev.yaml` | 1 | off | `finops-dev.example.com` |
| `values-staging.yaml` | 2 | off | `finops-staging.example.com` |
| `values-prod.yaml` | 3 | 3–10 pods, CPU 65% | `finops.example.com` |

The chart sets Pod Security defaults (non-root, no privilege escalation, all capabilities
dropped), startup/readiness/liveness probes on `/api/meta`, zone topology spread and an optional
PodDisruptionBudget. Add the Workload Identity annotation to `serviceAccount.annotations` so the
pods can reach BigQuery without key files:

```yaml
serviceAccount:
  annotations:
    iam.gke.io/gcp-service-account: finops-api@my-platform-project.iam.gserviceaccount.com
```

Validate the chart without a cluster:

```bash
helm lint ./helm/gcp-finops -f helm/gcp-finops/values-prod.yaml
helm template finops ./helm/gcp-finops -f helm/gcp-finops/values-prod.yaml
```

### Enable live ingestion in the cluster

`values.yaml` ships with `live.enabled: false`, so the chart renders without cloud access.
`values-prod.yaml` turns on the Cloud Monitoring pull for every GKE pod and node
(`FINOPS_GKE_SOURCE=monitoring`, `FINOPS_GKE_PROJECT_IDS`, hourly scan). Replace the
`REPLACE_PROJECT` placeholders with the billing project and the projects whose GKE clusters should
be scanned, then run the deploy command below.

Billing stays on the bundled dataset until the Cloud Billing detailed export exists: enable
**Billing → Billing export → BigQuery export** (EU multi-region only), create
`v_billing_normalized` and `agg_daily` from [docs/real-gcp-data.md](docs/real-gcp-data.md), then set
`live.billing.enabled: true`. Flipping it earlier only produces a failed pull, which keeps the
previous snapshot and shows the error on `/api/data-source`.

The Google service account needs:

- `roles/bigquery.dataViewer` on the billing export dataset and `roles/bigquery.jobUser` on the
  billing project (only when `live.billing.enabled` is true);
- `roles/monitoring.viewer` on every scanned project.

```bash
helm upgrade --install finops ./helm/gcp-finops \
  --namespace finops --create-namespace \
  -f helm/gcp-finops/values-prod.yaml \
  --set live.gke.projectIds={$PROJECT,$DATA_PROJECT} \
  --set serviceAccount.annotations.iam\.gke\.io/gcp-service-account=finops-api@$PROJECT.iam.gserviceaccount.com \
  --set image.repository=europe-west2-docker.pkg.dev/$PROJECT/finops/gcp-finops \
  --set image.tag=1.0.0
```

After the export and aggregate table exist, add
`--set live.billing.enabled=true --set live.billing.projectId=$PROJECT`.

Verify the pods picked the live sources up:

```bash
kubectl -n finops port-forward svc/finops 8080:80
curl -s localhost:8080/api/data-source   # source=bigquery once billing is enabled
curl -s localhost:8080/api/gke/status     # source=monitoring, lastError=null
```

## Real GCP data

The bundled dataset is synthetic so the product runs without credentials. The live path is
implemented in `io.finops.billing` and pulls a BigQuery aggregate of the Cloud Billing detailed
usage cost export on a schedule:

```bash
java -jar target/gcp-cost-optimization-1.0.0.jar \
  --finops.billing.source=bigquery \
  --finops.billing.gcp.project-id=my-platform-project \
  --finops.billing.gcp.dataset=finops \
  --finops.billing.gcp.table=agg_daily \
  --finops.billing.refresh-interval-seconds=300
```

Billing export is not a streaming feed, so “real time” means a scheduled pull: the first pull
starts immediately on a virtual thread without blocking startup, then repeats every interval.
A failed pull keeps the last good snapshot. The UI polls `/api/data-source` and refetches every
chart every 60 seconds; the header button forces a pull via `POST /api/data-source/refresh`.

The resource footprint pull reuses the same snapshot. For each service it reads the Cloud Billing
usage quantity over the trailing 30 days — `GB-month` for provisioned and stored capacity,
`vCPU-hour` for Compute Engine cores and `GiB` for Cloud Logging ingest — takes the median day to
remove weekend dips and one-off spikes, and joins the resource counts from the inventory snapshot.
This works without extra credentials for both synthetic mode and the live BigQuery export.

To create the export, normalized view, daily aggregate and the optional resource snapshot, follow
[docs/real-gcp-data.md](docs/real-gcp-data.md). The API shape and every screen stay unchanged.

## GKE telemetry

Nothing is imported by hand. Costs come from the Cloud Billing export pull and Kubernetes
telemetry comes from the Cloud Monitoring API: `kubernetes.io/container/cpu/core_usage_time`,
`.../memory/used_bytes`, `.../cpu/request_cores`, `.../memory/request_bytes` and the node
`allocatable_cores` / `allocatable_bytes` series. The scan runs hourly by default, averages the
configured window, attributes each pod's cost from its reserved share of the node and explains why
the rest of the node is idle (empty node, reserved-but-unused requests, fragmented capacity,
GPU-bound, low utilisation).

```bash
java -jar target/gcp-cost-optimization-1.0.0.jar \
  --finops.gke.source=monitoring \
  --finops.gke.project-ids=my-platform-project,my-data-project \
  --finops.gke.scan-interval-seconds=3600 \
  --finops.gke.window-minutes=60
```

Grant the runtime service account `roles/monitoring.viewer` on every observed project. Cluster
and namespace names are mapped to environment and use case by name, or explicitly with
`finops.gke.labels.cluster-environments` and `finops.gke.labels.namespace-usecases`. A failed pull
keeps the previous snapshot, so the page stays populated. Without credentials the bundled
deterministic cluster inventory is served instead.

## Authentication: Application Default Credentials (ADC)

ADC is the credential lookup convention used by every Google client library, so the same image
runs locally and in the cluster without embedding keys. The clients try these sources in order:

1. the service account JSON file referenced by `GOOGLE_APPLICATION_CREDENTIALS`;
2. the local ADC file created by `gcloud auth application-default login`;
3. the metadata server of the runtime (GCE, GKE, Cloud Run) — on GKE this is Workload Identity;
4. the gcloud CLI user credentials, as a last resort for some libraries.

| Command | Used by |
| --- | --- |
| `gcloud auth login` | the gcloud CLI only |
| `gcloud auth application-default login` | this application (writes the ADC file) |
| `gcloud auth application-default print-access-token` | verifies that ADC currently works |

Local development needs step 1 or 2: run `gcloud auth application-default login` and point the
billing settings at a reachable project. On GKE, step 3 supplies short-lived federated tokens, so
no key file is stored in the cluster:

```yaml
serviceAccount:
  annotations:
    iam.gke.io/gcp-service-account: finops-api@my-platform-project.iam.gserviceaccount.com
```

The Google service account needs `roles/monitoring.viewer` on every scanned project, plus
`roles/bigquery.jobUser` on the billing project and `roles/bigquery.dataViewer` on the export
dataset once billing is live. Check the resolved source and any credential error without reading
logs:

```bash
curl -s localhost:8080/api/data-source   # source, configuredSource, lastError
curl -s localhost:8080/api/gke/status    # source, configuredSource, lastError
```

Both endpoints keep serving the previous snapshot when a pull fails, so a missing ADC never takes
the UI down.

## API

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/meta` | Filter options, project metadata, data range, deployment regions |
| GET | `/api/overview` | KPIs, daily trend, breakdowns, monthly trend, anomalies, top recommendations |
| GET | `/api/costs/series` | Time series by one or more dimensions and granularity |
| GET | `/api/costs/table` | Drilldown table with previous-period comparison and sparklines |
| GET | `/api/costs/records` | Paginated raw line items |
| GET | `/api/costs/export.csv` | CSV export of the current slice (UTF-8, BOM for Excel) |
| GET | `/api/recommendations` | Backlog + summary; `PATCH /api/recommendations/{id}` updates status |
| GET | `/api/resources` | Resource inventory findings with filtered summary |
| GET | `/api/resources/footprint` | Compute Engine, Cloud Storage, Cloud SQL and Cloud Logging size by service and project |
| GET | `/api/resources/footprint/details` | Resource-level drill-down with project, name wildcard, label and cost filters |
| GET | `/api/anomalies` | Detected deviations with severity and likely cause |
| GET | `/api/budgets` | Monthly envelopes, actuals and burn-rate forecast |
| GET | `/api/pricing` | Pricing models, services, rate cards, regions |
| GET | `/api/data-source` | Active source, last pull, line count, duration, last error |
| POST | `/api/data-source/refresh` | Pull the billing snapshot now |
| GET | `/api/gke/overview` | Pod and node KPIs plus waste grouped by `dimension` (`usecase`, `environment`, `project`, `cluster`, `namespace`) |
| GET | `/api/gke/pods` | Pod-level drill-down with CPU/memory requests, utilisation, cost attribution and findings |
| GET | `/api/gke/nodes` | Node utilisation, allocatable capacity, idle reason and reclaimable cost |
| GET | `/api/gke/status` | Scan source, last scan, interval, window, pod/node counts and last error |
| POST | `/api/gke/refresh` | Run the pod and node scan now |

Shared query parameters: `from`, `to`, repeated `project`, `env`, `usecase`, `service`,
`sku`, `region`, `zone`, `pricingModel`, plus `q` for free text.

## Optimisation engine

Each recommendation carries the metric that triggered it, the estimated monthly saving,
effort, risk, confidence and the exact action. The rule set covers:

- idle instances and non-production shutdown scheduling
- rightsizing compute, memory, Cloud SQL, Redis, GKE node pools and Vertex endpoints
- unattached disks, stale snapshots and over-provisioned volumes
- Cloud Storage lifecycle tiering and log retention
- unused load balancers and reserved static IPs
- Cloud SQL high availability in non-production
- on-demand baseline → 1-year / 3-year commitments
- BigQuery on-demand → autoscaling editions
- DR replication volume and CDN origin offload
- GPU training on Spot with checkpointing

Guardrails encoded in the copy and logic: never resize without p95 headroom, target disposable
environments first, and commit the floor rather than the seasonal peak — so cost reduction does
not degrade the end-user experience.

## Data notes

The bundled dataset is **synthetic but deterministic** and exists so the full product is
runnable without cloud credentials. Pricing is indicative EU list pricing for planning, excluding
VAT, negotiated discounts and free tiers; reconcile against the live Cloud Billing SKU catalogue
before booking commitments.
