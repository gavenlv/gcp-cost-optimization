package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Recommendation;
import io.finops.domain.Resource;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the recommendation catalogue from the current resource inventory and
 * the curated cross-resource plays.
 *
 * <p>Keeping construction separate from querying lets the service stay focused
 * on filtering, status transitions and summaries (single responsibility).</p>
 */
@Component
public class RecommendationCatalogueFactory {

    private final Dataset dataset;

    public RecommendationCatalogueFactory(Dataset dataset) {
        this.dataset = dataset;
    }

    /** Returns an immutable catalogue keyed by recommendation id. */
    public Map<String, Recommendation> build() {
        Map<String, Recommendation> next = new LinkedHashMap<>();
        for (Resource resource : dataset.resources()) {
            if (resource.potentialSavings() >= 1) {
                Recommendation recommendation = fromResource(resource);
                next.put(recommendation.id(), recommendation);
            }
        }
        for (Recommendation recommendation : aggregateRecommendations()) {
            next.put(recommendation.id(), recommendation);
        }
        return java.util.Collections.unmodifiableMap(next);
    }

    private Recommendation fromResource(Resource resource) {
        Profile profile = profile(resource.ruleId());
        String title = title(resource);
        String description = resource.finding() + ". " + resource.recommendation()
                + " Estimated saving: €" + Math.round(resource.potentialSavings()) + " per month.";

        List<Recommendation.Evidence> evidence = new ArrayList<>();
        evidence.add(new Recommendation.Evidence("Environment", resource.environment()));
        evidence.add(new Recommendation.Evidence("Region / zone",
                resource.zone().isBlank() ? resource.region() : resource.zone()));
        if (resource.cpuPct() != null) {
            evidence.add(new Recommendation.Evidence("Average CPU (14d)", Math.round(resource.cpuPct()) + "%"));
        }
        if (resource.memoryPct() != null) {
            evidence.add(new Recommendation.Evidence("Memory utilisation", Math.round(resource.memoryPct()) + "%"));
        }
        if (resource.diskUsedPct() != null) {
            evidence.add(new Recommendation.Evidence("Disk utilisation", Math.round(resource.diskUsedPct()) + "%"));
        }
        if (resource.lastActiveDays() != null) {
            evidence.add(new Recommendation.Evidence("Inactive for", resource.lastActiveDays() + " days"));
        }
        evidence.add(new Recommendation.Evidence("Monthly cost", "€" + Math.round(resource.monthlyCost())));
        evidence.add(new Recommendation.Evidence("Configuration", resource.machineType()));
        evidence.add(new Recommendation.Evidence("Confidence", Math.round(profile.confidence() * 100) + "%"));

        return new Recommendation(
                "rec-" + resource.id(),
                resource.ruleId(),
                title,
                description,
                profile.category(),
                serviceFor(resource.type()),
                resource.projectId(),
                resource.projectName(),
                resource.environment(),
                resource.region(),
                resource.name(),
                round(resource.monthlyCost()),
                round(resource.potentialSavings()),
                profile.effort(),
                profile.risk(),
                profile.confidence(),
                "open",
                resource.recommendation(),
                List.copyOf(evidence),
                detectedAt(resource)
        );
    }

    private List<Recommendation> aggregateRecommendations() {
        List<Recommendation> list = new ArrayList<>();

        list.add(new Recommendation(
                "rec-commit-prod-core-compute",
                "commitment",
                "Commit 1-year capacity for production compute",
                "53% of production compute in eu-west2 still runs on-demand despite a stable 90-day footprint across three zones. "
                        + "A resource-based 1-year commitment covers the checkout and payments workloads without locking in the seasonal peak.",
                "Commitments",
                "Compute Engine",
                "ecom-prod-core",
                "Commerce Core Platform",
                "production",
                "eu-west2",
                "checkout-api-01 … payments-worker-02",
                1960,
                725,
                "low",
                "low",
                0.90,
                "open",
                "Purchase 1-year resource-based commitments for the on-demand baseline",
                List.of(
                        new Recommendation.Evidence("On-demand compute", "€1,960 / month"),
                        new Recommendation.Evidence("Commitment discount", "37% (1-year)"),
                        new Recommendation.Evidence("Utilisation stability", "92% of daily peak for 90 days"),
                        new Recommendation.Evidence("Break-even", "6.4 months into a 12-month term")
                ),
                LocalDate.of(2026, 11, 21)
        ));

        list.add(new Recommendation(
                "rec-commit-prod-sql",
                "commitment",
                "Add Cloud SQL commitments for production databases",
                "Production PostgreSQL instances have run continuously for more than a year with flat CPU. "
                        + "A 3-year commitment would cut the vCPU and memory line items; HA replicas remain covered.",
                "Commitments",
                "Cloud SQL",
                "ecom-prod-core",
                "Commerce Core Platform",
                "production",
                "eu-west2",
                "sql-checkout-prod, sql-catalogue-prod",
                2430,
                980,
                "low",
                "medium",
                0.83,
                "open",
                "Purchase 3-year Cloud SQL commitments for the production baseline",
                List.of(
                        new Recommendation.Evidence("Committed baseline", "€2,430 / month"),
                        new Recommendation.Evidence("Commitment discount", "40% blended"),
                        new Recommendation.Evidence("Term", "36 months"),
                        new Recommendation.Evidence("Coverage after change", "78% of database spend")
                ),
                LocalDate.of(2026, 11, 18)
        ));

        list.add(new Recommendation(
                "rec-bq-editions",
                "pricing-model",
                "Move variable BigQuery spend to autoscaling editions",
                "On-demand query cost grew 38% quarter over quarter while slot demand is bursty. "
                        + "Enterprise edition with autoscaling removes the per-TiB premium and caps spend at the reservation level.",
                "Pricing model",
                "BigQuery",
                "ecom-prod-data",
                "Commerce Data Platform",
                "production",
                "EU",
                "bq-analytics-on-demand",
                9500,
                1140,
                "medium",
                "medium",
                0.80,
                "open",
                "Reserve a 100-slot baseline with autoscaling and enable BI Engine for dashboards",
                List.of(
                        new Recommendation.Evidence("On-demand analysis", "€9,500 / month"),
                        new Recommendation.Evidence("Query growth (QoQ)", "+38%"),
                        new Recommendation.Evidence("Slot utilisation", "baseline 42%, p95 310 slots"),
                        new Recommendation.Evidence("BI Engine", "would absorb 31% of scanned bytes")
                ),
                LocalDate.of(2026, 11, 23)
        ));

        list.add(new Recommendation(
                "rec-dr-replication",
                "networking",
                "Replicate deltas to eu-west1 instead of full objects",
                "The DR bucket receives full-object replication from eu-west2, producing 8.3 TB of inter-region egress each month. "
                        + "Switching to incremental transfer and excluding build artefacts keeps the RPO target.",
                "Networking",
                "Cloud Storage",
                "ecom-dr",
                "Disaster Recovery",
                "production",
                "eu-west1",
                "gcs-backups-dr",
                750,
                640,
                "medium",
                "medium",
                0.76,
                "open",
                "Enable incremental backup transfer and exclude reconstructible artefacts",
                List.of(
                        new Recommendation.Evidence("Inter-region egress", "8.3 TB / month"),
                        new Recommendation.Evidence("RPO target", "15 minutes (unaffected)"),
                        new Recommendation.Evidence("Reconstructible data", "41% of replicated bytes"),
                        new Recommendation.Evidence("Estimated saving", "85% of egress line item")
                ),
                LocalDate.of(2026, 11, 12)
        ));

        list.add(new Recommendation(
                "rec-cdn-origin",
                "networking",
                "Serve product media from edge cache",
                "Origin egress from eu-west2 for product media is billed at premium tier rates while cache hit ratio sits at 61%. "
                        + "Extending TTL and pre-warming the catalogue cut origin fetches without changing perceived latency.",
                "Networking",
                "Cloud CDN",
                "ecom-prod-core",
                "Commerce Core Platform",
                "production",
                "eu-west2",
                "lb-frontend",
                1900,
                1200,
                "medium",
                "low",
                0.84,
                "open",
                "Extend cache TTL for immutable media and pre-warm the top 2,000 SKUs",
                List.of(
                        new Recommendation.Evidence("Cache hit ratio", "61% (target 88%)"),
                        new Recommendation.Evidence("Origin egress", "€1,900 / month"),
                        new Recommendation.Evidence("User impact", "none — cached latency improves"),
                        new Recommendation.Evidence("Implementation", "CDN policy + cache headers")
                ),
                LocalDate.of(2026, 11, 16)
        ));

        list.add(new Recommendation(
                "rec-commit-gke",
                "commitment",
                "Commit the GKE data platform baseline",
                "The data platform node pools in eu-west2 run at a stable 44% utilisation on on-demand E2 capacity. "
                        + "Committing the worker baseline and keeping autoscaling headroom on-demand reduces spend without constraining batch jobs.",
                "Commitments",
                "Kubernetes Engine",
                "ecom-prod-data",
                "Commerce Data Platform",
                "production",
                "eu-west2",
                "gke-data-pool",
                1900,
                570,
                "low",
                "low",
                0.86,
                "open",
                "Purchase 1-year commitments for 60% of GKE worker capacity",
                List.of(
                        new Recommendation.Evidence("Pool spend", "€1,900 / month"),
                        new Recommendation.Evidence("Committed share", "60%"),
                        new Recommendation.Evidence("Discount", "37% (1-year)"),
                        new Recommendation.Evidence("Autoscaling headroom", "40% kept on-demand")
                ),
                LocalDate.of(2026, 11, 19)
        ));

        return list;
    }

    private static String title(Resource resource) {
        String name = resource.name();
        return switch (resource.ruleId()) {
            case "idle-vm" -> "Stop idle instance " + name;
            case "scheduling" -> "Schedule shutdown for " + name;
            case "rightsize-vm" -> "Downsize under-utilised instance " + name;
            case "rightsize-memory" -> "Right-size memory for " + name;
            case "unattached-disk" -> "Delete unattached disk " + name;
            case "oversized-disk" -> "Shrink over-provisioned disk " + name;
            case "stale-snapshot" -> "Delete stale snapshot " + name;
            case "storage-lifecycle" -> "Add lifecycle policy to " + name;
            case "nonprod-ha" -> "Disable HA on non-production " + name;
            case "rightsize-database" -> "Right-size Cloud SQL instance " + name;
            case "rightsize-cache" -> "Downsize Redis instance " + name;
            case "kubernetes-rightsize" -> "Right-size GKE node pool " + name;
            case "unused-lb" -> "Remove idle load balancer " + name;
            case "unused-ip" -> "Release unused static IP " + name;
            case "log-retention" -> "Tighten log retention on " + name;
            case "orchestration" -> "Right-size Composer environment " + name;
            case "rightsize-endpoint" -> "Right-size Vertex AI endpoint " + name;
            case "pricing-model" -> "Move " + name + " to a cheaper pricing model";
            case "dr-standby" -> "Optimise DR warm standby " + name;
            default -> "Optimise " + name;
        };
    }

    private static String serviceFor(String resourceType) {
        return switch (resourceType) {
            case "VM", "DISK", "SNAPSHOT" -> "Compute Engine";
            case "BUCKET" -> "Cloud Storage";
            case "CLOUD_SQL" -> "Cloud SQL";
            case "REDIS" -> "Memorystore";
            case "GKE_NODE_POOL" -> "Kubernetes Engine";
            case "LOAD_BALANCER" -> "Cloud Load Balancing";
            case "STATIC_IP" -> "Networking";
            case "LOGGING_BUCKET" -> "Cloud Logging";
            case "COMPOSER" -> "Cloud Composer";
            case "VERTEX_ENDPOINT" -> "Vertex AI";
            case "BIGQUERY_DATASET" -> "BigQuery";
            default -> "Compute Engine";
        };
    }

    private static LocalDate detectedAt(Resource resource) {
        return switch (resource.ruleId()) {
            case "unused-lb", "unused-ip" -> LocalDate.of(2026, 11, 8);
            case "stale-snapshot", "unattached-disk" -> LocalDate.of(2026, 11, 14);
            case "commitment" -> LocalDate.of(2026, 11, 20);
            default -> LocalDate.of(2026, 11, 24);
        };
    }

    private record Profile(String category, String effort, String risk, double confidence) {
    }

    private static Profile profile(String rule) {
        return switch (rule) {
            case "idle-vm" -> new Profile("Idle resources", "low", "low", 0.94);
            case "scheduling" -> new Profile("Scheduling", "low", "low", 0.90);
            case "rightsize-vm" -> new Profile("Rightsizing", "medium", "low", 0.86);
            case "rightsize-memory" -> new Profile("Rightsizing", "medium", "low", 0.80);
            case "unattached-disk" -> new Profile("Storage", "low", "low", 0.98);
            case "oversized-disk" -> new Profile("Storage", "medium", "low", 0.82);
            case "stale-snapshot" -> new Profile("Storage", "low", "medium", 0.90);
            case "storage-lifecycle" -> new Profile("Storage", "low", "low", 0.92);
            case "nonprod-ha" -> new Profile("Databases", "medium", "medium", 0.78);
            case "rightsize-database" -> new Profile("Databases", "medium", "medium", 0.82);
            case "rightsize-cache" -> new Profile("Databases", "low", "low", 0.85);
            case "kubernetes-rightsize" -> new Profile("Kubernetes", "medium", "medium", 0.80);
            case "unused-lb" -> new Profile("Networking", "low", "low", 0.97);
            case "unused-ip" -> new Profile("Networking", "low", "low", 0.99);
            case "log-retention" -> new Profile("Observability", "low", "medium", 0.86);
            case "orchestration" -> new Profile("Rightsizing", "medium", "low", 0.80);
            case "rightsize-endpoint" -> new Profile("Rightsizing", "medium", "medium", 0.78);
            case "pricing-model" -> new Profile("Pricing model", "medium", "medium", 0.82);
            case "dr-standby" -> new Profile("Resilience", "medium", "high", 0.72);
            case "commitment" -> new Profile("Commitments", "low", "low", 0.90);
            case "networking" -> new Profile("Networking", "medium", "medium", 0.80);
            default -> new Profile("Rightsizing", "medium", "medium", 0.75);
        };
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
