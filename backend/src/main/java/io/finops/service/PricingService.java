package io.finops.service;

import io.finops.domain.PricingCatalog;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Curated reference of how the services on our bill are charged, with indicative
 * eu-west2 (London, primary) and eu-west1 (Belgium, DR) list prices in USD.
 */
@Service
public class PricingService {

    private final PricingCatalog catalog = build();

    public PricingCatalog catalog() {
        return catalog;
    }

    private static PricingCatalog.Rate rate(String sku, String unit, double london, double belgium, String notes) {
        return new PricingCatalog.Rate(sku, unit, london, belgium, notes);
    }

    private static PricingCatalog.ServicePricing service(String service, String category, String billingModel,
                                                         String commitment, List<String> optimizations,
                                                         PricingCatalog.Rate... rates) {
        return new PricingCatalog.ServicePricing(service, category, billingModel, commitment, List.of(rates), optimizations);
    }

    private static PricingCatalog build() {
        List<PricingCatalog.Region> regions = List.of(
                new PricingCatalog.Region("eu-west2", "London", "Primary",
                        "All production traffic terminates here. Highest list price of the two regions but the lowest latency for our UK and EU-West customer base."),
                new PricingCatalog.Region("eu-west1", "Belgium", "DR / backup",
                        "Warm standby, database replicas and backup buckets only. Roughly 5% cheaper than London, but not a latency substitute for primary traffic."),
                new PricingCatalog.Region("EU", "Multi-region (EU)", "Data gravity",
                        "Used for Cloud Storage and BigQuery datasets that must survive a regional outage. Replicated storage carries a small premium."),
                new PricingCatalog.Region("global", "Global", "Control plane",
                        "Load balancing, DNS, CDN and identity resources billed globally rather than per region.")
        );

        List<PricingCatalog.Model> models = List.of(
                new PricingCatalog.Model("on-demand", "On-demand",
                        "Pay list price per second or per request with no upfront commitment.",
                        "Spiky, unpredictable or short-lived workloads; new services before demand is proven.",
                        "Highest unit price. Sustained-use discounts apply automatically to some Compute Engine usage."),
                new PricingCatalog.Model("sustained", "Sustained use",
                        "Automatic discounts when a Compute Engine instance runs for more than 25% of the month, tiering up to 30%.",
                        "Long-running VMs where commitments are not yet justified.",
                        "Applies only to Compute Engine; does not stack with committed-use discounts."),
                new PricingCatalog.Model("commit-1y", "Committed use — 1 year",
                        "Commit to a baseline of vCPU, memory, slots or nodes for 12 months; typically 37% off Compute Engine and 20–37% off databases.",
                        "Steady production baselines with at least 90 days of stable utilisation.",
                        "12-month lock-in. Commit only the floor, never the seasonal peak."),
                new PricingCatalog.Model("commit-3y", "Committed use — 3 years",
                        "Three-year commitment with the deepest discount — up to 55% for Compute Engine, 40–52% for Cloud SQL.",
                        "Long-lived platforms such as checkout, catalogue and core databases.",
                        "Requires accurate 36-month forecasting; changing machine families is restricted."),
                new PricingCatalog.Model("spot", "Spot (preemptible)",
                        "Spare capacity at 60–91% off, evictable with 30 seconds of notice.",
                        "Batch ETL, CI runners, ML training with checkpointing and stateless workers.",
                        "Not suitable for serving traffic or single-instance stateful workloads."),
                new PricingCatalog.Model("autopilot", "GKE Autopilot",
                        "Pay per pod vCPU, memory and ephemeral storage instead of per node.",
                        "Small platform teams that want bin-packing and node management handled.",
                        "Per-pod rates can exceed well-utilised self-managed nodes at scale."),
                new PricingCatalog.Model("edition", "BigQuery editions",
                        "Capacity-based slot commitments with autoscaling, replacing per-TiB on-demand query pricing.",
                        "Predictable or bursty analytics with dashboards and scheduled pipelines.",
                        "Slot baselines are billed continuously; over-scaling without reservations can cost more.")
        );

        List<PricingCatalog.ServicePricing> services = List.of(
                service("Compute Engine", "Compute",
                        "Per second, 1-minute minimum. Machine family × region determines the rate.",
                        "Resource-based CUDs: 1-year 37%, 3-year 55%. Sustained-use discounts are automatic for on-demand VMs.",
                        List.of("Right-size instances below 18% CPU", "Commit the steady-state floor",
                                "Use Spot for batch and CI", "Delete unattached persistent disks"),
                        rate("N2 vCPU", "vCPU-hour", 0.0381, 0.0356, "Balanced Intel/AMD; default for checkout"),
                        rate("N2 memory", "GB-hour", 0.0051, 0.0048, ""),
                        rate("E2 vCPU", "vCPU-hour", 0.0214, 0.0200, "Shared-core friendly; staging and dev"),
                        rate("E2 memory", "GB-hour", 0.0028, 0.0027, ""),
                        rate("C3 vCPU", "vCPU-hour", 0.0415, 0.0390, "Compute-optimised; payments"),
                        rate("A2 A100 GPU", "GPU-hour", 2.48, 2.32, "Training; Spot is roughly 70% cheaper"),
                        rate("Balanced PD", "GB-month", 0.085, 0.080, ""),
                        rate("SSD PD", "GB-month", 0.157, 0.148, ""),
                        rate("Snapshot storage", "GB-month", 0.022, 0.021, "Delete beyond the compliance window")
                ),
                service("Kubernetes Engine", "Containers",
                        "Cluster management fee per cluster plus worker node compute. Autopilot bills per pod.",
                        "GKE committed-use discounts: 1-year 37%, 3-year 55% on Autopilot and node fees.",
                        List.of("One free zonal cluster per billing account", "Bin-pack / enable autopilot",
                                "Turn off dev clusters at night", "Use committed capacity for the node baseline"),
                        rate("Cluster management", "hour", 0.0888, 0.0832, "One zonal cluster free per billing account"),
                        rate("Autopilot vCPU", "vCPU-hour", 0.0381, 0.0356, "Includes node management"),
                        rate("Autopilot memory", "GB-hour", 0.0042, 0.0039, ""),
                        rate("E2 worker vCPU", "vCPU-hour", 0.0214, 0.0200, "Self-managed node pool")
                ),
                service("Cloud Run", "Serverless",
                        "Per 100 ms of vCPU and memory while a request is handled, plus per-million requests.",
                        "No long-term commitment; request-based only.",
                        List.of("Set minimum instances to zero outside peak", "Right-size CPU/memory per service",
                                "Keep concurrency high to reduce instance count"),
                        rate("vCPU", "vCPU-second", 0.0000222, 0.0000208, "Billed per 100 ms"),
                        rate("Memory", "GB-second", 0.0000025, 0.0000023, ""),
                        rate("Requests", "million requests", 0.36, 0.34, "First 2 million free per month")
                ),
                service("Cloud SQL", "Databases",
                        "Per vCPU-hour and memory-hour while the instance runs, plus SSD and backup storage.",
                        "1-year 37%, 3-year 45–55% commitments on vCPU and memory.",
                        List.of("Disable HA in non-production", "Right-size to observed p95",
                                "Use zonal for staging and test", "Schedule backups outside peak hours"),
                        rate("PostgreSQL vCPU", "vCPU-hour", 0.0559, 0.0522, "Enterprise edition"),
                        rate("PostgreSQL memory", "GB-hour", 0.0093, 0.0087, ""),
                        rate("SSD storage", "GB-month", 0.157, 0.148, ""),
                        rate("HA replica", "multiplier", 2.0, 2.0, "Regional availability doubles compute")
                ),
                service("Cloud Storage", "Storage",
                        "Per GB-month by storage class, plus operations and retrieval. Early deletion is prorated.",
                        "No commitments; lifecycle rules are the main lever.",
                        List.of("Lifecycle Standard → Nearline at 30 days", "Coldline/Archive for backups",
                                "Enable object lifecycle on data lake partitions", "Delete orphaned multipart uploads"),
                        rate("Standard", "GB-month", 0.023, 0.0215, "Hot data, multi-region EU"),
                        rate("Nearline", "GB-month", 0.011, 0.0103, "30-day minimum, access monthly"),
                        rate("Coldline", "GB-month", 0.0044, 0.0041, "90-day minimum, access quarterly"),
                        rate("Archive", "GB-month", 0.0013, 0.0012, "365-day minimum, compliance only"),
                        rate("Class A operations", "10k ops", 0.045, 0.042, "Writes and listing"),
                        rate("Class B operations", "10k ops", 0.0036, 0.0034, "Reads"),
                        rate("Nearline retrieval", "GB", 0.009, 0.0085, "Charged when objects are read")
                ),
                service("BigQuery", "Analytics",
                        "On-demand per TiB scanned, or capacity-based editions billed per slot-hour.",
                        "Editions: 1-year and 3-year slot commitments, 20–40% off.",
                        List.of("Partition and cluster tables", "Add BI Engine for dashboards",
                                "Route recurring SQL to editions", "Set custom quotas per team"),
                        rate("On-demand analysis", "TiB scanned", 5.80, 5.80, "EU multi-region"),
                        rate("Active logical storage", "GB-month", 0.0185, 0.0185, "Edited in the last 90 days"),
                        rate("Long-term storage", "GB-month", 0.0093, 0.0093, "Automatic after 90 days untouched"),
                        rate("Enterprise edition slot", "slot-hour", 0.048, 0.048, "Baseline + autoscaling"),
                        rate("BI Engine", "GB-hour", 0.0372, 0.0372, "In-memory acceleration")
                ),
                service("Cloud Dataflow", "Data processing",
                        "Per vCPU-hour, memory-hour and shuffle GB while workers are running.",
                        "No commitments; use Flexible Resource Scheduling for batch.",
                        List.of("Enable Flexible Resource Scheduling for batch", "Right-size worker count",
                                "Use streaming engine to cut worker memory"),
                        rate("vCPU", "vCPU-hour", 0.056, 0.0522, "Batch and streaming"),
                        rate("Memory", "GB-hour", 0.0036, 0.0034, ""),
                        rate("Shuffle", "GB", 0.011, 0.0103, "")
                ),
                service("Cloud Dataproc", "Data processing",
                        "Dataproc surcharge per vCPU-hour on top of the underlying Compute Engine cost.",
                        "No commitment on the surcharge; commit the underlying VMs.",
                        List.of("Use Spot for worker nodes", "Ephemeral clusters per job",
                                "Right-size primary and worker nodes"),
                        rate("vCPU surcharge", "vCPU-hour", 0.035, 0.0326, "Premium tier"),
                        rate("Memory surcharge", "GB-hour", 0.0028, 0.0026, "")
                ),
                service("Pub/Sub", "Messaging",
                        "Per GiB delivered through the message delivery path, plus retention storage.",
                        "No commitments.",
                        List.of("Reduce duplicate subscriptions", "Use exactly-once only where required",
                                "Set retention to the minimum viable window"),
                        rate("Message delivery", "GiB", 0.037, 0.0345, "After the 10 GiB free tier")
                ),
                service("Bigtable", "Databases",
                        "Per node-hour with storage billed per GB-month on SSD.",
                        "1-year and 3-year node commitments available.",
                        List.of("Right-size node count", "Use HDD for cold tables",
                                "Delete abandoned tables and backups"),
                        rate("Node", "node-hour", 0.65, 0.61, "SSD"),
                        rate("SSD storage", "GB-month", 0.17, 0.16, "")
                ),
                service("Memorystore", "Databases",
                        "Per GB-hour while the Redis instance is provisioned.",
                        "No commitments; sizing is the main lever.",
                        List.of("Downsize instances below 40% memory", "Delete unused dev caches",
                                "Use basic tier for non-production"),
                        rate("Redis M1", "GB-hour", 0.049, 0.0459, "Basic tier"),
                        rate("Redis M2", "GB-hour", 0.065, 0.0609, "Standard tier with replica")
                ),
                service("Networking", "Networking",
                        "Premium-tier egress per GB, inter-region transfer per GB, Cloud NAT per hour plus data processing.",
                        "No commitments.",
                        List.of("Keep traffic inside eu-west2", "Use CDN for cacheable egress",
                                "Make DR replication incremental", "Review NAT data processing"),
                        rate("Premium egress", "GB", 0.09, 0.09, "First 10 TB; tiered after"),
                        rate("Inter-region egress", "GB", 0.02, 0.02, "eu-west2 ↔ eu-west1"),
                        rate("Cloud NAT gateway", "hour", 0.044, 0.041, ""),
                        rate("Cloud NAT processing", "GB", 0.0045, 0.0042, "")
                ),
                service("Cloud Load Balancing", "Networking",
                        "Per forwarding rule-hour plus data processing per GB.",
                        "No commitments.",
                        List.of("Delete load balancers with no traffic", "Consolidate staging rules",
                                "Release unattached static addresses"),
                        rate("Forwarding rule", "hour", 0.0225, 0.021, "External HTTPS"),
                        rate("Data processing", "GB", 0.008, 0.0075, "")
                ),
                service("Cloud CDN", "Networking",
                        "Per GB of cache egress plus cache fill from origin.",
                        "No commitments; volume tiers apply.",
                        List.of("Raise hit ratio before adding capacity", "Pre-warm immutable assets",
                                "Use origin shielding for media"),
                        rate("Cache egress", "GB", 0.02, 0.0185, ""),
                        rate("Cache fill", "GB", 0.01, 0.0092, "")
                ),
                service("Cloud Logging", "Observability",
                        "Per GiB ingested above the free tier, plus storage beyond the 30-day default retention.",
                        "No commitments.",
                        List.of("Route debug logs to a 7-day bucket", "Exclude health-check noise",
                                "Set exclusions at the folder level", "Keep audit logs at 30 days"),
                        rate("Data ingest", "GiB", 0.46, 0.42, "First 50 GiB free per project"),
                        rate("Storage", "GB-month", 0.0092, 0.0085, "Beyond default retention")
                ),
                service("Cloud Monitoring", "Observability",
                        "Per 1,000 API samples above the free allotment.",
                        "No commitments.",
                        List.of("Drop high-cardinality custom metrics", "Shorten metric retention"),
                        rate("API samples", "1k samples", 0.25, 0.23, "First 150k free")
                ),
                service("Cloud Composer", "Data processing",
                        "Per environment-hour based on environment size; worker and scheduler capacity included.",
                        "No commitments; environment size is the lever.",
                        List.of("Use Composer 2 autoscaling", "Reduce worker minimums",
                                "Turn off unused dev environments"),
                        rate("Environment (small)", "hour", 0.32, 0.30, "Composer 2, autoscaling enabled")
                ),
                service("Vertex AI", "AI / ML",
                        "Training per GPU/TPU-hour, prediction per node-hour or per 1,000 predictions.",
                        "1-year and 3-year commitments on prediction capacity.",
                        List.of("Use Spot for training", "Scale endpoints to zero off-peak",
                                "Right-size minimum replicas", "Batch offline predictions"),
                        rate("Prediction", "node-hour", 0.052, 0.048, "n1-standard-4 equivalent"),
                        rate("Training GPU", "GPU-hour", 1.35, 1.25, "On-demand; Spot ~70% cheaper"),
                        rate("Workbench vCPU", "vCPU-hour", 0.0381, 0.0356, "")
                ),
                service("Cloud Build", "CI/CD",
                        "Per build-minute for the default pool; private pools billed per vCPU-hour.",
                        "No commitments.",
                        List.of("Cache dependencies between steps", "Use smaller machine types",
                                "Run builds only on changed paths"),
                        rate("Build minute", "build-minute", 0.003, 0.0028, "Default pool")
                ),
                service("Cloud Armor", "Security",
                        "Per policy-month plus per million requests inspected.",
                        "No commitments.",
                        List.of("Consolidate policies", "Scope rules to the services that need them"),
                        rate("Policy", "policy-month", 0.70, 0.65, ""),
                        rate("Requests", "million requests", 0.75, 0.70, "")
                ),
                service("Cloud DNS", "Networking",
                        "Per managed zone-month plus per million queries.",
                        "No commitments.",
                        List.of("Remove unused zones", "Consolidate public zones"),
                        rate("Managed zone", "zone-month", 0.18, 0.17, ""),
                        rate("Queries", "million queries", 0.36, 0.34, "")
                ),
                service("Artifact Registry", "CI/CD",
                        "Per GB-month of stored artifacts.",
                        "No commitments.",
                        List.of("Add cleanup policies", "Keep 30 days of images",
                                "Deduplicate base images"),
                        rate("Storage", "GB-month", 0.08, 0.075, "")
                ),
                service("Secret Manager", "Security",
                        "Per secret-month plus access operations.",
                        "No commitments.",
                        List.of("Delete unused versions", "Cache secrets in the runtime"),
                        rate("Secret", "secret-month", 0.05, 0.046, ""),
                        rate("Access operations", "10k ops", 0.03, 0.028, "")
                ),
                service("Cloud KMS", "Security",
                        "Per active key version-month plus cryptographic operations.",
                        "No commitments.",
                        List.of("Destroy old key versions", "Use envelope encryption"),
                        rate("Key version", "key-month", 0.05, 0.046, ""),
                        rate("Operations", "10k ops", 0.03, 0.028, "")
                )
        );

        return new PricingCatalog(
                "USD",
                "2026-11-01",
                "Indicative list prices for planning, excluding VAT, negotiated discounts and free-tier allowances. "
                        + "Always reconcile against the live Cloud Billing SKU catalogue before booking commitments.",
                regions,
                models,
                services
        );
    }
}
