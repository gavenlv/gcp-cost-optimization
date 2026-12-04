package io.finops.data;

import io.finops.domain.CostRecord;
import io.finops.domain.Resource;
import io.finops.domain.ResourceDetail;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic synthetic billing dataset that mirrors the shape of a GCP Cloud
 * Billing BigQuery export, enriched with FinOps labels (project, environment,
 * usecase) and joined to a resource inventory.
 *
 * <p>Amounts are in USD and the workload shape reflects our topology:
 * eu-west2 (London) is the primary region and eu-west1 (Belgium) is the DR site.</p>
 */
@Component
public class Dataset {

    public static final LocalDate DATA_START = LocalDate.of(2025, 10, 1);
    public static final LocalDate DATA_END = LocalDate.of(2026, 11, 28);

    private static final String ON_DEMAND = "on-demand";
    private static final String COMMIT_1Y = "commit-1y";
    private static final String COMMIT_3Y = "commit-3y";
    private static final String SPOT = "spot";
    private static final String SUSTAINED = "sustained";
    private static final String AUTOPILOT = "autopilot";
    private static final String EDITION = "edition";

    private final List<Line> lines = new ArrayList<>();
    private volatile List<CostRecord> records = new ArrayList<>();
    private volatile List<Resource> resources = new ArrayList<>();
    private volatile List<ResourceDetail> inventoryDetails = new ArrayList<>();
    private volatile Map<String, ProjectInfo> projects = new LinkedHashMap<>();
    private volatile LocalDate minDate = DATA_START;
    private volatile LocalDate maxDate = DATA_END;
    private volatile String source = "synthetic";
    private volatile Map<String, Integer> inventoryCounts = new LinkedHashMap<>();

    /** Explicit cost shocks used by the anomaly detector and the investigation feed. */
    private static final Map<String, Double> EVENTS = Map.ofEntries(
            Map.entry("ecom-prod-core|Cloud Storage|2026-11-18", 6.0),
            Map.entry("ecom-prod-core|Networking|2026-11-18", 1.9),
            Map.entry("ecom-prod-core|Cloud CDN|2026-11-18", 2.4),
            Map.entry("ecom-prod-data|BigQuery|2026-10-27", 4.1),
            Map.entry("ecom-prod-shared|Cloud Logging|2026-09-15", 3.2),
            Map.entry("ecom-prod-data|Cloud Storage|2026-11-05", 2.8),
            Map.entry("ecom-prod-core|Compute Engine|2026-08-19", 1.9),
            Map.entry("ecom-prod-ml|Vertex AI|2026-07-08", 2.5),
            Map.entry("ecom-prod-shared|Networking|2026-06-24", 2.6),
            Map.entry("ecom-staging|Compute Engine|2026-10-12", 2.2),
            Map.entry("ecom-dev|Compute Engine|2026-09-02", 2.6),
            Map.entry("ecom-prod-data|Cloud Dataflow|2026-08-05", 2.0),
            Map.entry("ecom-prod-ml|Compute Engine|2026-11-20", 2.7),
            Map.entry("ecom-prod-core|*|2026-11-23", 1.45),
            Map.entry("ecom-prod-data|*|2026-11-23", 1.30),
            Map.entry("ecom-prod-ml|*|2026-11-23", 1.20)
    );

    public Dataset() {
        registerProjects();
        defineBillingLines();
        generateRecords();
        defineResources();
        this.records = List.copyOf(records);
        this.resources = List.copyOf(resources);
        this.inventoryDetails = List.copyOf(inventoryDetails);
        this.projects = Collections.unmodifiableMap(new LinkedHashMap<>(projects));
        this.inventoryCounts = Collections.unmodifiableMap(new LinkedHashMap<>(inventoryCounts));
        this.minDate = DATA_START;
        this.maxDate = DATA_END;
        this.source = "synthetic";
    }

    /** Replaces the warehouse contents with a freshly pulled snapshot. */
    public synchronized void apply(BillingSnapshot snapshot) {
        this.records = List.copyOf(snapshot.records());
        this.resources = List.copyOf(snapshot.resources());
        this.projects = Collections.unmodifiableMap(new LinkedHashMap<>(snapshot.projects()));
        this.inventoryDetails = detailsFrom(snapshot.resources());
        this.inventoryCounts = inventoryCounts(snapshot.resources());
        this.minDate = snapshot.minDate();
        this.maxDate = snapshot.maxDate();
        this.source = snapshot.source();
    }

    public List<CostRecord> records() {
        return records;
    }

    public List<Resource> resources() {
        return resources;
    }

    /** Full inventory rows backing the footprint drill-down. */
    public List<ResourceDetail> inventoryDetails() {
        return inventoryDetails;
    }

    /**
     * Number of inventory items of a type in a project. The synthetic dataset
     * counts every defined resource, including healthy ones that never raise a
     * finding. Snapshots pulled from BigQuery only carry the rows present in the
     * optional resource table.
     */
    public int inventoryCount(String projectId, String type) {
        return inventoryCounts.getOrDefault(inventoryKey(projectId, type), 0);
    }

    private static Map<String, Integer> inventoryCounts(List<Resource> resources) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Resource resource : resources) {
            counts.merge(inventoryKey(resource.projectId(), resource.type()), 1, Integer::sum);
        }
        return Collections.unmodifiableMap(counts);
    }

    private void count(String projectId, String type) {
        inventoryCounts.merge(inventoryKey(projectId, type), 1, Integer::sum);
    }

    private static String inventoryKey(String projectId, String type) {
        return projectId + "|" + type;
    }

    public Map<String, ProjectInfo> projects() {
        return projects;
    }

    public LocalDate minDate() {
        return minDate;
    }

    public LocalDate maxDate() {
        return maxDate;
    }

    public String source() {
        return source;
    }

    public record ProjectInfo(String id, String name, String environment, String owner, String costCenter) {
    }

    private record Line(String projectId, String usecase, String service, String sku, String region, String zone,
                        String pricingModel, double monthlyBase, String unit, double unitPrice,
                        double discountRate, double weekendFactor) {
    }

    private void registerProjects() {
        project("ecom-prod-core", "Commerce Core Platform", "production", "Storefront SRE", "CC-1042");
        project("ecom-prod-data", "Commerce Data Platform", "production", "Data Platform", "CC-2110");
        project("ecom-prod-ml", "ML & Personalisation", "production", "ML Platform", "CC-2231");
        project("ecom-prod-shared", "Shared Platform Services", "production", "Platform Engineering", "CC-1001");
        project("ecom-dr", "Disaster Recovery", "production", "Reliability Engineering", "CC-1001");
        project("ecom-staging", "Staging Environment", "staging", "Storefront SRE", "CC-3300");
        project("ecom-dev", "Development Sandbox", "development", "Engineering Enablement", "CC-4410");
        project("ecom-test", "Integration Testing", "test", "QA Engineering", "CC-4420");
    }

    private void project(String id, String name, String environment, String owner, String costCenter) {
        projects.put(id, new ProjectInfo(id, name, environment, owner, costCenter));
    }

    // ------------------------------------------------------------------
    // Billing lines
    // ------------------------------------------------------------------

    private void defineBillingLines() {
        defineCorePlatform();
        defineDataPlatform();
        defineMlPlatform();
        defineSharedServices();
        defineDrSite();
        defineNonProduction();
    }

    private void defineCorePlatform() {
        String p = "ecom-prod-core";
        // Compute Engine - checkout is fully on-demand despite being a steady 24/7 load.
        zoned(p, "checkout", "Compute Engine", "N2 Instance Core running in EMEA", "eu-west2", ON_DEMAND, 900, "vCPU-hour", 0.0381);
        zoned(p, "checkout", "Compute Engine", "N2 Instance Ram running in EMEA", "eu-west2", ON_DEMAND, 480, "GB-hour", 0.0051);
        zoned(p, "catalogue", "Compute Engine", "N2 Instance Core running in EMEA", "eu-west2", COMMIT_1Y, 700, "vCPU-hour", 0.0381);
        zoned(p, "catalogue", "Compute Engine", "N2 Instance Ram running in EMEA", "eu-west2", COMMIT_1Y, 370, "GB-hour", 0.0051);
        zoned(p, "cart", "Compute Engine", "N2 Instance Core running in EMEA", "eu-west2", COMMIT_3Y, 420, "vCPU-hour", 0.0381);
        zoned(p, "cart", "Compute Engine", "N2 Instance Ram running in EMEA", "eu-west2", COMMIT_3Y, 220, "GB-hour", 0.0051);
        zoned(p, "payments", "Compute Engine", "C3 Instance Core running in EMEA", "eu-west2", ON_DEMAND, 380, "vCPU-hour", 0.0415);
        zoned(p, "payments", "Compute Engine", "C3 Instance Ram running in EMEA", "eu-west2", ON_DEMAND, 200, "GB-hour", 0.0055);
        zoned(p, "storefront", "Compute Engine", "Balanced PD Capacity", "eu-west2", ON_DEMAND, 150, "GB-month", 0.085);
        zoned(p, "checkout", "Compute Engine", "SSD backed PD Capacity", "eu-west2", ON_DEMAND, 220, "GB-month", 0.157);
        add(p, "checkout", "Compute Engine", "Storage PD Snapshot", "eu-west2", "", ON_DEMAND, 180, "GB-month", 0.022);

        add(p, "storefront", "Cloud Run", "Cloud Run vCPU", "eu-west2", "", ON_DEMAND, 950, "vCPU-second", 0.0000222);
        add(p, "storefront", "Cloud Run", "Cloud Run Memory", "eu-west2", "", ON_DEMAND, 420, "GB-second", 0.0000025);
        add(p, "storefront", "Cloud Run", "Cloud Run Requests", "eu-west2", "", ON_DEMAND, 180, "million requests", 0.36);

        add(p, "checkout", "Cloud SQL", "Cloud SQL for PostgreSQL: vCPU", "eu-west2", "", COMMIT_1Y, 900, "vCPU-hour", 0.0559);
        add(p, "checkout", "Cloud SQL", "Cloud SQL for PostgreSQL: Memory", "eu-west2", "", COMMIT_1Y, 350, "GB-hour", 0.0093);
        add(p, "checkout", "Cloud SQL", "Cloud SQL for PostgreSQL: SSD Storage", "eu-west2", "", ON_DEMAND, 220, "GB-month", 0.157);
        add(p, "cart", "Memorystore", "Memorystore for Redis M1", "eu-west2", "", ON_DEMAND, 620, "GB-hour", 0.049);

        add(p, "storefront", "Cloud Load Balancing", "Forwarding Rule", "global", "", ON_DEMAND, 100, "hour", 0.0225);
        add(p, "storefront", "Cloud Load Balancing", "Data Processing", "eu-west2", "", ON_DEMAND, 180, "GB", 0.008);
        add(p, "catalogue", "Pub/Sub", "Message Delivery", "eu-west2", "", ON_DEMAND, 520, "GiB", 0.037);

        add(p, "storefront", "Cloud Storage", "Standard Storage EMEA", "EU", "", ON_DEMAND, 950, "GB-month", 0.023);
        add(p, "storefront", "Cloud Storage", "Class A Operations EMEA", "EU", "", ON_DEMAND, 120, "10k operations", 0.045);
        add(p, "storefront", "Cloud Storage", "Network Egress from EMEA", "eu-west2", "", ON_DEMAND, 1900, "GB", 0.09);

        add(p, "storefront", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 1400, "GB", 0.09);
        add(p, "checkout", "Networking", "Inter-region Egress", "eu-west2", "", ON_DEMAND, 350, "GB", 0.02);
        add(p, "storefront", "Networking", "Cloud NAT Gateway", "eu-west2", "", ON_DEMAND, 380, "hour", 0.044);

        add(p, "storefront", "Cloud Logging", "Logging Data Ingest", "eu-west2", "", ON_DEMAND, 600, "GiB", 0.46);
        add(p, "storefront", "Cloud Logging", "Logging Storage", "eu-west2", "", ON_DEMAND, 180, "GB-month", 0.0092);
        add(p, "storefront", "Monitoring", "Monitoring API Samples", "global", "", ON_DEMAND, 140, "1k samples", 0.25);
        add(p, "checkout", "Artifact Registry", "Artifact Registry Storage", "eu-west2", "", ON_DEMAND, 90, "GB-month", 0.08);
        add(p, "storefront", "Cloud CDN", "Cloud CDN Cache Egress", "eu-west2", "", ON_DEMAND, 620, "GB", 0.02);
        add(p, "storefront", "Cloud CDN", "Cloud CDN Cache Fill", "eu-west2", "", ON_DEMAND, 160, "GB", 0.01);
        add(p, "storefront", "Cloud Armor", "Cloud Armor Policy", "global", "", ON_DEMAND, 180, "policy-month", 0.7);
        add(p, "payments", "Secret Manager", "Secret Manager Secret", "global", "", ON_DEMAND, 35, "secret-month", 0.05);
        add(p, "payments", "Cloud KMS", "Cloud KMS Key Version", "eu-west2", "", ON_DEMAND, 60, "key-month", 0.05);
    }

    private void defineDataPlatform() {
        String p = "ecom-prod-data";
        add(p, "analytics", "BigQuery", "Analysis (On-demand)", "EU", "", ON_DEMAND, 9500, "TiB", 5.8);
        add(p, "analytics", "BigQuery", "Active Logical Storage", "EU", "", ON_DEMAND, 1100, "GB-month", 0.0185);
        add(p, "analytics", "BigQuery", "Long-term Logical Storage", "EU", "", ON_DEMAND, 700, "GB-month", 0.0093);
        add(p, "reporting", "BigQuery", "Editions Slots (Enterprise)", "EU", "", EDITION, 2800, "slot-hour", 0.048);

        add(p, "etl-pipeline", "Cloud Dataflow", "Dataflow vCPU", "eu-west2", "", ON_DEMAND, 1900, "vCPU-hour", 0.056);
        add(p, "etl-pipeline", "Cloud Dataflow", "Dataflow Memory", "eu-west2", "", ON_DEMAND, 700, "GB-hour", 0.0036);
        add(p, "etl-pipeline", "Cloud Dataproc", "Dataproc vCPU", "eu-west2", "", ON_DEMAND, 1300, "vCPU-hour", 0.035);
        add(p, "etl-pipeline", "Cloud Dataproc", "Dataproc Memory", "eu-west2", "", SUSTAINED, 400, "GB-hour", 0.0028);

        add(p, "analytics", "Cloud Storage", "Standard Storage EMEA", "EU", "", ON_DEMAND, 2300, "GB-month", 0.023);
        add(p, "analytics", "Cloud Storage", "Nearline Storage EMEA", "EU", "", ON_DEMAND, 600, "GB-month", 0.011);
        add(p, "analytics", "Cloud Storage", "Class A Operations EMEA", "EU", "", ON_DEMAND, 250, "10k operations", 0.045);
        add(p, "streaming-ingest", "Pub/Sub", "Message Delivery", "eu-west2", "", ON_DEMAND, 850, "GiB", 0.037);
        add(p, "streaming-ingest", "Bigtable", "Bigtable Node", "eu-west2", "", ON_DEMAND, 1420, "node-hour", 0.65);
        add(p, "etl-pipeline", "Cloud Composer", "Cloud Composer Environment", "eu-west2", "", ON_DEMAND, 1150, "hour", 0.32);
        zoned(p, "streaming-ingest", "Compute Engine", "N2 Instance Core running in EMEA", "eu-west2", COMMIT_1Y, 2400, "vCPU-hour", 0.0381);
        zoned(p, "streaming-ingest", "Compute Engine", "SSD backed PD Capacity", "eu-west2", ON_DEMAND, 240, "GB-month", 0.157);
        add(p, "reporting", "Cloud SQL", "Cloud SQL for PostgreSQL: vCPU", "eu-west2", "", COMMIT_1Y, 650, "vCPU-hour", 0.0559);
        add(p, "reporting", "Cloud SQL", "Cloud SQL for PostgreSQL: Memory", "eu-west2", "", COMMIT_1Y, 250, "GB-hour", 0.0093);
        add(p, "analytics", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 600, "GB", 0.09);
        add(p, "analytics", "Cloud Logging", "Logging Data Ingest", "eu-west2", "", ON_DEMAND, 420, "GiB", 0.46);
    }

    private void defineMlPlatform() {
        String p = "ecom-prod-ml";
        add(p, "recommendations", "Vertex AI", "Vertex AI Prediction", "eu-west2", "", ON_DEMAND, 3800, "node-hour", 0.052);
        add(p, "search-ranking", "Vertex AI", "Vertex AI Training", "eu-west2", "", ON_DEMAND, 2600, "GPU-hour", 1.35);
        zoned(p, "recommendations", "Compute Engine", "A2 Instance GPU running in EMEA", "eu-west2", ON_DEMAND, 5200, "GPU-hour", 2.48);

        add(p, "recommendations", "Kubernetes Engine", "Autopilot vCPU", "eu-west2", "", AUTOPILOT, 1500, "vCPU-hour", 0.0381);
        add(p, "recommendations", "Kubernetes Engine", "Autopilot Memory", "eu-west2", "", AUTOPILOT, 600, "GB-hour", 0.0042);
        add(p, "feature-store", "BigQuery", "Analysis (On-demand)", "EU", "", ON_DEMAND, 400, "TiB", 5.8);
        add(p, "feature-store", "BigQuery", "Active Logical Storage", "EU", "", ON_DEMAND, 400, "GB-month", 0.0185);
        add(p, "feature-store", "Bigtable", "Bigtable Node", "eu-west2", "", ON_DEMAND, 950, "node-hour", 0.65);
        add(p, "recommendations", "Cloud Storage", "Standard Storage EMEA", "EU", "", ON_DEMAND, 300, "GB-month", 0.023);
        add(p, "recommendations", "Memorystore", "Memorystore for Redis M1", "eu-west2", "", ON_DEMAND, 320, "GB-hour", 0.049);
        add(p, "recommendations", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 350, "GB", 0.09);
    }

    private void defineSharedServices() {
        String p = "ecom-prod-shared";
        add(p, "networking", "Networking", "Cloud NAT Gateway", "eu-west2", "", ON_DEMAND, 420, "hour", 0.044);
        add(p, "networking", "Networking", "Cloud NAT Data Processing", "eu-west2", "", ON_DEMAND, 180, "GB", 0.0045);
        add(p, "networking", "Cloud Load Balancing", "Forwarding Rule", "global", "", ON_DEMAND, 260, "hour", 0.0225);
        add(p, "observability", "Cloud Logging", "Logging Data Ingest", "eu-west2", "", ON_DEMAND, 950, "GiB", 0.46);
        add(p, "observability", "Cloud Logging", "Logging Storage", "eu-west2", "", ON_DEMAND, 240, "GB-month", 0.0092);
        add(p, "observability", "Monitoring", "Monitoring API Samples", "global", "", ON_DEMAND, 380, "1k samples", 0.25);
        add(p, "networking", "Cloud DNS", "Cloud DNS Zone", "global", "", ON_DEMAND, 70, "zone-month", 0.18);
        add(p, "networking", "Cloud DNS", "Cloud DNS Queries", "global", "", ON_DEMAND, 40, "million queries", 0.36);
        add(p, "security", "Cloud KMS", "Cloud KMS Key Version", "eu-west2", "", ON_DEMAND, 90, "key-month", 0.05);
        add(p, "security", "Secret Manager", "Secret Manager Secret", "global", "", ON_DEMAND, 45, "secret-month", 0.05);
        add(p, "ci-cd", "Artifact Registry", "Artifact Registry Storage", "eu-west2", "", ON_DEMAND, 180, "GB-month", 0.08);
        add(p, "ci-cd", "Cloud Build", "Build Minutes", "global", "", ON_DEMAND, 520, "build-minute", 0.003);
        add(p, "networking", "Cloud CDN", "Cloud CDN Cache Egress", "global", "", ON_DEMAND, 780, "GB", 0.02);
        add(p, "networking", "Cloud CDN", "Cloud CDN Cache Fill", "global", "", ON_DEMAND, 200, "GB", 0.01);
        add(p, "security", "Cloud Armor", "Cloud Armor Policy", "global", "", ON_DEMAND, 320, "policy-month", 0.7);
        add(p, "networking", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 900, "GB", 0.09);
        add(p, "networking", "Compute Engine", "E2 Instance Core running in EMEA", "eu-west2", "eu-west2-b", ON_DEMAND, 120, "vCPU-hour", 0.0214);
    }

    private void defineDrSite() {
        String p = "ecom-dr";
        add(p, "warm-standby", "Cloud SQL", "Cloud SQL for PostgreSQL: vCPU", "eu-west1", "", ON_DEMAND, 620, "vCPU-hour", 0.0559);
        add(p, "backup", "Cloud Storage", "Network Egress from EMEA", "eu-west1", "", ON_DEMAND, 750, "GB", 0.09);
        zones(p, "warm-standby", "Compute Engine", "N2 Instance Core running in EMEA", "eu-west1", ON_DEMAND, 1850, "vCPU-hour", 0.0381, 2);
        zones(p, "warm-standby", "Compute Engine", "SSD backed PD Capacity", "eu-west1", ON_DEMAND, 240, "GB-month", 0.157, 2);
        add(p, "backup", "Compute Engine", "Storage PD Snapshot", "eu-west1", "", ON_DEMAND, 380, "GB-month", 0.022);
        add(p, "warm-standby", "Memorystore", "Memorystore for Redis M1", "eu-west1", "", ON_DEMAND, 310, "GB-hour", 0.049);
        add(p, "backup", "BigQuery", "Active Logical Storage", "EU", "", ON_DEMAND, 280, "GB-month", 0.0185);
        add(p, "warm-standby", "Cloud Load Balancing", "Forwarding Rule", "global", "", ON_DEMAND, 60, "hour", 0.0225);
    }

    private void defineNonProduction() {
        // Staging
        String s = "ecom-staging";
        add(s, "pre-prod-validation", "Kubernetes Engine", "E2 Instance Core running in EMEA", "eu-west2", "", ON_DEMAND, 1900, "vCPU-hour", 0.0214);
        add(s, "pre-prod-validation", "Kubernetes Engine", "E2 Instance Ram running in EMEA", "eu-west2", "", ON_DEMAND, 700, "GB-hour", 0.0028);
        zoned(s, "integration-tests", "Compute Engine", "N2 Instance Core running in EMEA", "eu-west2", ON_DEMAND, 2000, "vCPU-hour", 0.0381);
        zoned(s, "integration-tests", "Compute Engine", "N2 Instance Ram running in EMEA", "eu-west2", ON_DEMAND, 600, "GB-hour", 0.0051);
        add(s, "pre-prod-validation", "Cloud SQL", "Cloud SQL for PostgreSQL: vCPU", "eu-west2", "", ON_DEMAND, 980, "vCPU-hour", 0.0559);
        add(s, "pre-prod-validation", "BigQuery", "Analysis (On-demand)", "EU", "", ON_DEMAND, 1000, "TiB", 5.8);
        add(s, "pre-prod-validation", "BigQuery", "Active Logical Storage", "EU", "", ON_DEMAND, 400, "GB-month", 0.0185);
        add(s, "pre-prod-validation", "Cloud Storage", "Standard Storage EMEA", "EU", "", ON_DEMAND, 450, "GB-month", 0.023);
        add(s, "pre-prod-validation", "Cloud Run", "Cloud Run vCPU", "eu-west2", "", ON_DEMAND, 520, "vCPU-second", 0.0000222);
        add(s, "pre-prod-validation", "Cloud Logging", "Logging Data Ingest", "eu-west2", "", ON_DEMAND, 380, "GiB", 0.46);
        add(s, "integration-tests", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 520, "GB", 0.09);
        add(s, "integration-tests", "Cloud Dataflow", "Dataflow vCPU", "eu-west2", "", ON_DEMAND, 800, "vCPU-hour", 0.056);
        add(s, "integration-tests", "Pub/Sub", "Message Delivery", "eu-west2", "", ON_DEMAND, 220, "GiB", 0.037);
        add(s, "pre-prod-validation", "Memorystore", "Memorystore for Redis M1", "eu-west2", "", ON_DEMAND, 160, "GB-hour", 0.049);

        // Development
        String d = "ecom-dev";
        zoned(d, "feature-dev", "Compute Engine", "E2 Instance Core running in EMEA", "eu-west2", ON_DEMAND, 2400, "vCPU-hour", 0.0214);
        zoned(d, "feature-dev", "Compute Engine", "E2 Instance Ram running in EMEA", "eu-west2", ON_DEMAND, 700, "GB-hour", 0.0028);
        add(d, "feature-dev", "Kubernetes Engine", "Autopilot vCPU", "eu-west2", "", AUTOPILOT, 1350, "vCPU-hour", 0.0381);
        add(d, "feature-dev", "Cloud SQL", "Cloud SQL for PostgreSQL: vCPU", "eu-west2", "", ON_DEMAND, 520, "vCPU-hour", 0.0559);
        add(d, "sandbox", "BigQuery", "Analysis (On-demand)", "EU", "", ON_DEMAND, 620, "TiB", 5.8);
        add(d, "sandbox", "BigQuery", "Active Logical Storage", "EU", "", ON_DEMAND, 200, "GB-month", 0.0185);
        add(d, "sandbox", "Cloud Storage", "Standard Storage EMEA", "EU", "", ON_DEMAND, 380, "GB-month", 0.023);
        add(d, "sandbox", "Vertex AI", "Vertex AI Training", "eu-west2", "", SPOT, 540, "GPU-hour", 0.74);
        add(d, "feature-dev", "Cloud Run", "Cloud Run vCPU", "eu-west2", "", ON_DEMAND, 240, "vCPU-second", 0.0000222);
        add(d, "sandbox", "Pub/Sub", "Message Delivery", "eu-west2", "", ON_DEMAND, 140, "GiB", 0.037);
        add(d, "feature-dev", "Cloud Logging", "Logging Data Ingest", "eu-west2", "", ON_DEMAND, 190, "GiB", 0.46);
        add(d, "feature-dev", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 260, "GB", 0.09);

        // Test
        String t = "ecom-test";
        zoned(t, "e2e-tests", "Compute Engine", "E2 Instance Core running in EMEA", "eu-west2", ON_DEMAND, 1400, "vCPU-hour", 0.0214);
        add(t, "e2e-tests", "Kubernetes Engine", "E2 Instance Core running in EMEA", "eu-west2", "", ON_DEMAND, 700, "vCPU-hour", 0.0214);
        add(t, "e2e-tests", "Cloud SQL", "Cloud SQL for PostgreSQL: vCPU", "eu-west2", "", ON_DEMAND, 260, "vCPU-hour", 0.0559);
        add(t, "load-testing", "BigQuery", "Analysis (On-demand)", "EU", "", ON_DEMAND, 380, "TiB", 5.8);
        add(t, "load-testing", "Cloud Storage", "Standard Storage EMEA", "EU", "", ON_DEMAND, 150, "GB-month", 0.023);
        add(t, "e2e-tests", "Cloud Run", "Cloud Run vCPU", "eu-west2", "", ON_DEMAND, 180, "vCPU-second", 0.0000222);
        add(t, "load-testing", "Networking", "Premium Tier Egress", "eu-west2", "", ON_DEMAND, 120, "GB", 0.09);
        add(t, "e2e-tests", "Cloud Logging", "Logging Data Ingest", "eu-west2", "", ON_DEMAND, 90, "GiB", 0.46);
    }

    // ------------------------------------------------------------------
    // Record generation
    // ------------------------------------------------------------------

    private void generateRecords() {
        for (Line line : lines) {
            ProjectInfo project = projects.get(line.projectId());
            SplittableRandom rnd = new SplittableRandom(Objects.hash(line) * 1_000_003L + 17);
            double dailyBase = line.monthlyBase() / 30.0;
            for (LocalDate date = DATA_START; !date.isAfter(DATA_END); date = date.plusDays(1)) {
                double growth = Math.pow(1.005, ChronoUnit.MONTHS.between(DATA_START.withDayOfMonth(1), date.withDayOfMonth(1)));
                double seasonal = seasonal(date.getMonthValue());
                boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
                double noise = 1 + (rnd.nextDouble() - 0.5) * 0.13;
                double event = eventMultiplier(line.projectId(), line.service(), date);

                double gross = dailyBase * growth * seasonal * (weekend ? line.weekendFactor() : 1.0) * noise * event;
                double credits = gross * line.discountRate();
                double net = gross - credits;

                double usage = line.unitPrice() > 0 ? gross / line.unitPrice() : 0;

                records.add(new CostRecord(
                        date,
                        line.projectId(),
                        project.name(),
                        project.environment(),
                        line.usecase(),
                        line.service(),
                        line.sku(),
                        line.region(),
                        line.zone(),
                        line.pricingModel(),
                        round(usage, 2),
                        line.unit(),
                        round(line.unitPrice(), 6),
                        round(gross, 2),
                        round(credits, 2),
                        round(net, 2)
                ));
            }
        }
    }

    private static double seasonal(int month) {
        return switch (month) {
            case 1 -> 0.90;
            case 2 -> 0.93;
            case 3 -> 0.99;
            case 4 -> 0.98;
            case 5 -> 0.99;
            case 6 -> 0.97;
            case 7 -> 0.94;
            case 8 -> 0.96;
            case 9 -> 1.02;
            case 10 -> 1.06;
            case 11 -> 1.15;
            case 12 -> 1.18;
            default -> 1.0;
        };
    }

    private static double eventMultiplier(String projectId, String service, LocalDate date) {
        String key = projectId + "|" + service + "|" + date;
        Double specific = EVENTS.get(key);
        if (specific != null) {
            return specific;
        }
        Double wide = EVENTS.get(projectId + "|*|" + date);
        return wide != null ? wide : 1.0;
    }

    private static double round(double value, int places) {
        double factor = Math.pow(10, places);
        return Math.round(value * factor) / factor;
    }

    // ------------------------------------------------------------------
    // Line builders
    // ------------------------------------------------------------------

    private void add(String projectId, String usecase, String service, String sku, String region, String zone,
                     String model, double monthlyBase, String unit, double unitPrice) {
        add(projectId, usecase, service, sku, region, zone, model, monthlyBase, unit, unitPrice, discountFor(model));
    }

    private void add(String projectId, String usecase, String service, String sku, String region, String zone,
                     String model, double monthlyBase, String unit, double unitPrice, double discountRate) {
        ProjectInfo p = projects.get(projectId);
        double weekendFactor = switch (p.environment()) {
            case "production" -> 0.92;
            case "staging" -> 0.45;
            case "development" -> 0.12;
            default -> 0.20;
        };
        lines.add(new Line(projectId, usecase, service, sku, region, zone, model, monthlyBase, unit,
                unitPrice, discountRate, weekendFactor));
    }

    private void zoned(String projectId, String usecase, String service, String sku, String region,
                       String model, double monthlyTotal, String unit, double unitPrice) {
        String[] zs = zonesFor(region);
        double[] weights = {0.30, 0.40, 0.30};
        for (int i = 0; i < zs.length; i++) {
            add(projectId, usecase, service, sku, region, zs[i], model, monthlyTotal * weights[i], unit, unitPrice);
        }
    }

    private void zones(String projectId, String usecase, String service, String sku, String region,
                       String model, double monthlyTotal, String unit, double unitPrice, int count) {
        String[] zs = zonesFor(region);
        for (int i = 0; i < Math.min(count, zs.length); i++) {
            add(projectId, usecase, service, sku, region, zs[i], model, monthlyTotal / count, unit, unitPrice);
        }
    }

    private static String[] zonesFor(String region) {
        return switch (region) {
            case "eu-west2" -> new String[]{"eu-west2-a", "eu-west2-b", "eu-west2-c"};
            case "eu-west1" -> new String[]{"eu-west1-a", "eu-west1-b", "eu-west1-c"};
            default -> new String[]{""};
        };
    }

    private static double discountFor(String model) {
        return switch (model) {
            case COMMIT_1Y -> 0.37;
            case COMMIT_3Y -> 0.55;
            case SUSTAINED -> 0.18;
            default -> 0.0;
        };
    }

    // ------------------------------------------------------------------
    // Resource inventory
    // ------------------------------------------------------------------

    private void defineResources() {
        // Production core compute
        vm("checkout-api-01", "ecom-prod-core", "checkout", "eu-west2-a", "n2-standard-16", 34, 61, 545);
        vm("checkout-api-02", "ecom-prod-core", "checkout", "eu-west2-b", "n2-standard-16", 41, 58, 560);
        vm("checkout-api-03", "ecom-prod-core", "checkout", "eu-west2-c", "n2-standard-16", 29, 55, 520);
        vm("catalogue-api-01", "ecom-prod-core", "catalogue", "eu-west2-a", "n2-standard-8", 22, 44, 465);
        vm("catalogue-api-02", "ecom-prod-core", "catalogue", "eu-west2-b", "n2-standard-8", 17, 39, 460);
        vm("catalogue-api-03", "ecom-prod-core", "catalogue", "eu-west2-c", "n2-standard-8", 25, 47, 470);
        vm("cart-api-01", "ecom-prod-core", "cart", "eu-west2-a", "n2-standard-4", 4, 18, 380);
        vm("cart-api-02", "ecom-prod-core", "cart", "eu-west2-b", "n2-standard-4", 3, 15, 375);
        vm("payments-worker-01", "ecom-prod-core", "payments", "eu-west2-b", "c3-standard-4", 12, 34, 415);
        vm("payments-worker-02", "ecom-prod-core", "payments", "eu-west2-c", "c3-standard-4", 9, 28, 410);
        vm("search-api-01", "ecom-prod-core", "storefront", "eu-west2-a", "n2-standard-8", 38, 52, 490);
        vm("search-api-02", "ecom-prod-core", "storefront", "eu-west2-b", "n2-standard-8", 36, 49, 485);

        // Data platform
        vm("kafka-broker-01", "ecom-prod-data", "streaming-ingest", "eu-west2-a", "n2-standard-16", 55, 70, 820);
        vm("kafka-broker-02", "ecom-prod-data", "streaming-ingest", "eu-west2-b", "n2-standard-16", 58, 72, 830);
        vm("kafka-broker-03", "ecom-prod-data", "streaming-ingest", "eu-west2-c", "n2-standard-16", 51, 68, 815);

        // ML platform
        count("ecom-prod-ml", "VM");
        detail("gpu-trainer-01", "VM", "Compute Engine", "ecom-prod-ml", "recommendations", "eu-west2",
                "eu-west2-a", "RUNNING", "a2-highgpu-1g", 12d, 85d, null, null, null, null,
                1850, 1018, labels("ecom-prod-ml", "recommendations", "machine-family", "a2-highgpu"));
        res("gpu-trainer-01", "VM", "ecom-prod-ml", "recommendations", "eu-west2", "eu-west2-a", "RUNNING",
                45.0, 63.0, null, null, 1850, "a2-highgpu-1g",
                "GPU training runs on on-demand capacity",
                "Move batch training to Spot VMs with checkpointing", 1018, "pricing-model");
        count("ecom-prod-ml", "VM");
        detail("gpu-trainer-02", "VM", "Compute Engine", "ecom-prod-ml", "recommendations", "eu-west2",
                "eu-west2-b", "RUNNING", "a2-highgpu-1g", 12d, 85d, null, null, null, null,
                1850, 1665, labels("ecom-prod-ml", "recommendations", "machine-family", "a2-highgpu"));
        res("gpu-trainer-02", "VM", "ecom-prod-ml", "recommendations", "eu-west2", "eu-west2-b", "RUNNING",
                8.0, 12.0, null, null, 1850, "a2-highgpu-1g",
                "GPU instance idle for 14 days (CPU 8%, no jobs)",
                "Stop or delete — training jobs have moved to the pipeline", 1665, "idle-vm");
        vm("inference-node-01", "ecom-prod-ml", "recommendations", "eu-west2-a", "n2-standard-8", 31, 58, 720);
        vm("inference-node-02", "ecom-prod-ml", "recommendations", "eu-west2-b", "n2-standard-8", 27, 52, 700);

        // Shared services
        vm("bastion-01", "ecom-prod-shared", "networking", "eu-west2-a", "e2-small", 2, 12, 58);
        vm("ci-runner-01", "ecom-prod-shared", "ci-cd", "eu-west2-b", "n2-standard-4", 11, 26, 185);
        vm("ci-runner-02", "ecom-prod-shared", "ci-cd", "eu-west2-c", "n2-standard-4", 9, 24, 180);

        // DR warm standby
        count("ecom-dr", "VM");
        detail("dr-standby-01", "VM", "Compute Engine", "ecom-dr", "warm-standby", "eu-west1",
                "eu-west1-a", "RUNNING", "n2-standard-8", 8d, 32d, null, null, null, null,
                620, 279, labels("ecom-dr", "warm-standby", "machine-family", "n2-standard"));
        res("dr-standby-01", "VM", "ecom-dr", "warm-standby", "eu-west1", "eu-west1-a", "RUNNING",
                3.0, 9.0, null, null, 620, "n2-standard-8",
                "Warm standby running full size while idle",
                "Keep a single zonal standby and scale the second node on failover", 279, "dr-standby");
        count("ecom-dr", "VM");
        detail("dr-standby-02", "VM", "Compute Engine", "ecom-dr", "warm-standby", "eu-west1",
                "eu-west1-b", "RUNNING", "n2-standard-8", 8d, 32d, null, null, null, null,
                610, 275, labels("ecom-dr", "warm-standby", "machine-family", "n2-standard"));
        res("dr-standby-02", "VM", "ecom-dr", "warm-standby", "eu-west1", "eu-west1-b", "RUNNING",
                2.0, 8.0, null, null, 610, "n2-standard-8",
                "Warm standby running full size while idle",
                "Keep a single zonal standby and scale the second node on failover", 275, "dr-standby");

        // Staging
        vm("stg-checkout-01", "ecom-staging", "pre-prod-validation", "eu-west2-a", "n2-standard-4", 9, 21, 390);
        vm("stg-catalogue-01", "ecom-staging", "pre-prod-validation", "eu-west2-b", "n2-standard-4", 4, 18, 380);
        vm("stg-batch-01", "ecom-staging", "integration-tests", "eu-west2-c", "n2-standard-4", 3, 12, 340);

        // Development
        vm("dev-sandbox-01", "ecom-dev", "feature-dev", "eu-west2-a", "e2-standard-4", 2, 9, 120);
        vm("dev-sandbox-02", "ecom-dev", "feature-dev", "eu-west2-b", "e2-standard-4", 3, 11, 130);
        vm("dev-sandbox-03", "ecom-dev", "feature-dev", "eu-west2-c", "e2-standard-4", 5, 14, 160);
        vm("dev-sandbox-04", "ecom-dev", "feature-dev", "eu-west2-a", "e2-standard-8", 11, 22, 240);
        vm("dev-ml-notebook-01", "ecom-dev", "sandbox", "eu-west2-a", "n2-standard-8", 1, 6, 310);

        // Test
        vm("test-runner-01", "ecom-test", "e2e-tests", "eu-west2-a", "e2-standard-4", 6, 19, 220);
        vm("test-runner-02", "ecom-test", "e2e-tests", "eu-west2-b", "e2-standard-4", 4, 16, 240);
        vm("test-runner-03", "ecom-test", "e2e-tests", "eu-west2-c", "e2-standard-4", 9, 24, 250);

        // Persistent disks
        disk("pd-orphan-01", "ecom-prod-core", "checkout", "eu-west2-a", "pd-ssd", 500, 72, false, 0);
        disk("pd-orphan-02", "ecom-prod-data", "streaming-ingest", "eu-west2-b", "pd-balanced", 2048, 170, false, 0);
        disk("pd-orphan-03", "ecom-staging", "pre-prod-validation", "eu-west2-c", "pd-ssd", 1024, 144, false, 0);
        disk("pd-orphan-04", "ecom-dev", "feature-dev", "eu-west2-a", "pd-balanced", 512, 43, false, 0);
        disk("pd-orphan-05", "ecom-test", "e2e-tests", "eu-west2-b", "pd-ssd", 250, 36, false, 0);
        disk("pd-orphan-06", "ecom-prod-ml", "recommendations", "eu-west2-c", "pd-ssd", 1024, 144, false, 0);
        disk("pd-kafka-01", "ecom-prod-data", "streaming-ingest", "eu-west2-a", "pd-ssd", 4096, 576, true, 22);

        // Snapshots
        snapshot("snapshot-old-01", "ecom-prod-data", "analytics", "eu-west2", 310, 212);
        snapshot("snapshot-old-02", "ecom-prod-core", "checkout", "eu-west2", 280, 168);
        snapshot("snapshot-old-03", "ecom-staging", "pre-prod-validation", "eu-west2", 190, 144);
        snapshot("snapshot-old-04", "ecom-prod-ml", "recommendations", "eu-west2", 120, 121);
        snapshot("snapshot-old-05", "ecom-dev", "sandbox", "eu-west2", 85, 156);

        // Cloud Storage buckets
        bucket("gcs-media-prod", "ecom-prod-core", "storefront", "EU", 22, 520, 12);
        bucket("gcs-lake-prod", "ecom-prod-data", "analytics", "EU", 40, 860, 38);
        bucket("gcs-logs-archive", "ecom-prod-shared", "observability", "EU", 18, 390, 4);
        bucket("gcs-backups-dr", "ecom-dr", "backup", "eu-west1", 12, 300, 20);
        bucket("gcs-models", "ecom-prod-ml", "recommendations", "EU", 1.2, 32, 45);
        bucket("gcs-staging-assets", "ecom-staging", "pre-prod-validation", "EU", 4, 95, 10);
        bucket("gcs-dev-scratch", "ecom-dev", "sandbox", "EU", 2.5, 60, 3);
        bucket("gcs-test-artifacts", "ecom-test", "e2e-tests", "EU", 1, 24, 6);

        // Cloud SQL
        sql("sql-checkout-prod", "ecom-prod-core", "checkout", "eu-west2", 38, 62, 1450, true);
        sql("sql-catalogue-prod", "ecom-prod-core", "catalogue", "eu-west2", 21, 44, 980, true);
        sql("sql-analytics-prod", "ecom-prod-data", "reporting", "eu-west2", 33, 58, 900, true);
        sql("sql-dr-replica", "ecom-dr", "warm-standby", "eu-west1", 5, 18, 620, true);
        sql("sql-staging", "ecom-staging", "pre-prod-validation", "eu-west2", 14, 28, 720, true);
        sql("sql-dev", "ecom-dev", "feature-dev", "eu-west2", 8, 21, 480, true);
        sql("sql-test", "ecom-test", "e2e-tests", "eu-west2", 6, 17, 240, true);

        // Memorystore
        redis("redis-cart-prod", "ecom-prod-core", "cart", "eu-west2", 20, 22, 640);
        redis("redis-sessions-prod", "ecom-prod-core", "checkout", "eu-west2", 10, 48, 310);
        redis("redis-staging", "ecom-staging", "pre-prod-validation", "eu-west2", 5, 12, 160);
        redis("redis-dev", "ecom-dev", "feature-dev", "eu-west2", 5, 4, 155);

        // GKE node pools
        nodePool("gke-data-pool", "ecom-prod-data", "analytics", "eu-west2", 44, 1900);
        nodePool("gke-ml-pool", "ecom-prod-ml", "recommendations", "eu-west2", 28, 2100);
        nodePool("gke-staging-pool", "ecom-staging", "pre-prod-validation", "eu-west2", 12, 2600);
        nodePool("gke-dev-pool", "ecom-dev", "feature-dev", "eu-west2", 9, 1350);
        nodePool("gke-test-pool", "ecom-test", "e2e-tests", "eu-west2", 7, 700);

        // Load balancers & addresses
        lb("lb-frontend", "ecom-prod-core", "storefront", "global", 4_100_000, 120);
        lb("lb-legacy-api", "ecom-prod-core", "catalogue", "global", 0, 65);
        lb("lb-staging-admin", "ecom-staging", "pre-prod-validation", "global", 1_200, 28);
        staticIp("ip-unused-01", "ecom-prod-core", "payments", "eu-west2", false, 18);
        staticIp("ip-unused-02", "ecom-dev", "feature-dev", "eu-west2", false, 18);

        // Observability
        logBucket("log-bucket-prod", "ecom-prod-shared", "eu-west2", 30, 950);
        logBucket("log-bucket-staging", "ecom-staging", "eu-west2", 30, 380);
        logBucket("log-bucket-dev", "ecom-dev", "eu-west2", 30, 190);

        // Analytics platforms
        res("composer-data-prod", "COMPOSER", "ecom-prod-data", "etl-pipeline", "eu-west2", "", "RUNNING",
                null, null, null, null, 1150, "composer-2-small",
                "Composer workers idle 78% of the time",
                "Reduce worker count and enable autoscaling", 288, "orchestration");
        res("vertex-endpoint-recs", "VERTEX_ENDPOINT", "ecom-prod-ml", "recommendations", "eu-west2", "", "RUNNING",
                null, null, null, null, 3200, "n1-standard-4",
                "Endpoint provisioned for peak, median utilisation 22%",
                "Reduce minimum replicas and enable scale-to-zero", 960, "rightsize-endpoint");
        res("bq-analytics-on-demand", "BIGQUERY_DATASET", "ecom-prod-data", "analytics", "EU", "", "ACTIVE",
                null, null, null, null, 9500, "on-demand",
                "Query spend grew 38% quarter over quarter",
                "Add BI Engine reservations and partition pruning guardrails", 1140, "pricing-model");
    }

    private void vm(String name, String projectId, String usecase, String zone, String machine,
                    double cpu, double memory, double cost) {
        count(projectId, "VM");
        ProjectInfo project = projects.get(projectId);
        MachineSpec spec = machineSpec(machine);
        String finding = null;
        String recommendation = null;
        double savings = 0;
        String rule = "";
        if (cpu < 5) {
            boolean production = "production".equals(project.environment());
            finding = "Idle — sustained CPU below 5%";
            recommendation = production
                    ? "Stop or delete the instance"
                    : "Schedule shutdown outside business hours";
            savings = cost * (production ? 0.92 : 0.65);
            rule = production ? "idle-vm" : "scheduling";
        } else if (cpu < 18) {
            finding = "Under-utilised — average CPU below 18%";
            recommendation = "Downsize to a smaller machine family";
            savings = cost * 0.42;
            rule = "rightsize-vm";
        } else if (memory < 25) {
            finding = "Memory over-provisioned";
            recommendation = "Reduce memory or move to a compute-optimised shape";
            savings = cost * 0.25;
            rule = "rightsize-memory";
        }
        detail(name, "VM", "Compute Engine", projectId, usecase, regionOf(zone), zone, "RUNNING",
                machine, spec.vCpu(), spec.memoryGb(), null, null, null, null, cost, savings,
                labels(projectId, usecase, "machine-family", machineFamily(machine)));
        if (finding != null) {
            res(name, "VM", projectId, usecase, regionOf(zone), zone, "RUNNING",
                    cpu, memory, null, null, cost, machine, finding, recommendation, savings, rule);
        }
    }

    private void disk(String name, String projectId, String usecase, String zone, String type,
                      int sizeGb, double cost, boolean attached, double usedPct) {
        String region = regionOf(zone);
        String finding = null;
        String recommendation = null;
        double savings = 0;
        String rule = "";
        String status;
        if (!attached) {
            status = "UNATTACHED";
            finding = "Unattached persistent disk";
            recommendation = "Snapshot once, then delete the disk";
            savings = cost;
            rule = "unattached-disk";
        } else if (usedPct < 30) {
            status = "ATTACHED";
            finding = "Provisioned capacity is more than 4x used space";
            recommendation = "Reduce volume size to the next tier";
            savings = cost * 0.30;
            rule = "oversized-disk";
        } else {
            status = "ATTACHED";
        }
        detail(name, "DISK", "Compute Engine", projectId, usecase, region, zone, status,
                type + " " + sizeGb + "GB", null, null, (double) sizeGb, null, null,
                attached ? usedPct : null, cost, savings,
                labels(projectId, usecase, "disk-type", type));
        if (finding != null) {
            res(name, "DISK", projectId, usecase, region, zone, status,
                    null, null, usedPct, 45, cost, type + " " + sizeGb + "GB",
                    finding, recommendation, savings, rule);
        }
    }

    private void snapshot(String name, String projectId, String usecase, String region,
                          double cost, int ageDays) {
        detail(name, "SNAPSHOT", "Compute Engine", projectId, usecase, region, "", "ACTIVE",
                "pd-snapshot", null, null, round(cost * 8, 2), null, null, null, cost,
                ageDays > 90 ? cost : 0,
                labels(projectId, usecase, "age-days", String.valueOf(ageDays)));
        if (ageDays > 90) {
            res(name, "SNAPSHOT", projectId, usecase, region, "", "ACTIVE",
                    null, null, null, ageDays, cost, "pd-snapshot",
                    "Snapshot retention exceeded 90 days",
                    "Confirm compliance window, then delete the snapshot", cost, "stale-snapshot");
        }
    }

    private void bucket(String name, String projectId, String usecase, String region,
                        double sizeTb, double cost, double accessedPct) {
        count(projectId, "BUCKET");
        double savings = accessedPct < 35
                ? accessedPct < 8 ? cost * 0.55 : cost * 0.40
                : 0;
        detail(name, "BUCKET", "Cloud Storage", projectId, usecase, region, "", "ACTIVE",
                sizeTb + " TB", null, null, round(sizeTb * 1000, 2), null, null, accessedPct,
                cost, savings, labels(projectId, usecase, "storage-class", "standard"));
        if (accessedPct < 35) {
            res(name, "BUCKET", projectId, usecase, region, "", "ACTIVE",
                    null, null, accessedPct, null, cost, sizeTb + " TB",
                    "Only " + (int) accessedPct + "% of objects read in the last 90 days",
                    "Apply a lifecycle rule to Nearline/Coldline after 30 days", savings, "storage-lifecycle");
        }
    }

    private void sql(String name, String projectId, String usecase, String region,
                     double cpu, double memory, double cost, boolean ha) {
        count(projectId, "CLOUD_SQL");
        ProjectInfo project = projects.get(projectId);
        boolean production = "production".equals(project.environment());
        MachineSpec spec = sqlSpec(cost);
        String finding = null;
        String recommendation = null;
        double savings = 0;
        String rule = "";
        if (!production && ha) {
            finding = "High availability enabled in a non-production environment";
            recommendation = "Switch to zonal availability";
            savings = cost * 0.45;
            rule = "nonprod-ha";
        } else if (cpu < 25) {
            finding = "Instance sized for peak load, average CPU " + (int) cpu + "%";
            recommendation = "Reduce vCPU and memory by one tier";
            savings = cost * 0.30;
            rule = "rightsize-database";
        }
        String machine = "PostgreSQL 16" + (ha ? " · HA" : " · Zonal");
        detail(name, "CLOUD_SQL", "Cloud SQL", projectId, usecase, region, "", "RUNNING",
                machine, spec.vCpu(), spec.memoryGb(), round(cost * 0.30, 2), null, null, null,
                cost, savings,
                labels(projectId, usecase, "engine", "postgresql", "ha", String.valueOf(ha)));
        if (finding != null) {
            res(name, "CLOUD_SQL", projectId, usecase, region, "", "RUNNING",
                    cpu, memory, null, null, cost, machine, finding, recommendation, savings, rule);
        }
    }

    private void redis(String name, String projectId, String usecase, String region,
                       double sizeGb, double usedPct, double cost) {
        if (usedPct >= 40) {
            return;
        }
        res(name, "REDIS", projectId, usecase, region, "", "RUNNING",
                null, null, usedPct, null, cost, "M1 " + (int) sizeGb + "GB",
                "Memory utilisation is " + (int) usedPct + "% of provisioned capacity",
                "Downsize to the next capacity tier", cost * (usedPct < 10 ? 0.50 : 0.35), "rightsize-cache");
    }

    private void nodePool(String name, String projectId, String usecase, String region,
                          double cpu, double cost) {
        if (cpu >= 35) {
            return;
        }
        res(name, "GKE_NODE_POOL", projectId, usecase, region, "", "RUNNING",
                cpu, null, null, null, cost, "3 nodes · e2-standard-8",
                "Node pool averages " + (int) cpu + "% CPU utilisation",
                "Enable autopilot/bin-packing and reduce node count", cost * 0.35, "kubernetes-rightsize");
    }

    private void lb(String name, String projectId, String usecase, String region,
                    int requestsPerDay, double cost) {
        if (requestsPerDay > 0) {
            return;
        }
        res(name, "LOAD_BALANCER", projectId, usecase, region, "", "ACTIVE",
                null, null, null, 45, cost, "global external HTTPS",
                "Forwarding rule received no traffic for 45 days",
                "Delete the load balancer and release the address", cost, "unused-lb");
    }

    private void staticIp(String name, String projectId, String usecase, String region,
                          boolean attached, double cost) {
        if (attached) {
            return;
        }
        res(name, "STATIC_IP", projectId, usecase, region, "", "RESERVED",
                null, null, null, 60, cost, "regional IPv4",
                "Reserved static address is not attached to any resource",
                "Release the address", cost, "unused-ip");
    }

    private void logBucket(String name, String projectId, String region, int retentionDays, double cost) {
        count(projectId, "LOGGING_BUCKET");
        double savings = cost * (projectId.contains("prod") ? 0.30 : 0.50);
        detail(name, "LOGGING_BUCKET", "Cloud Logging", projectId, "observability", region, "", "ACTIVE",
                retentionDays + "-day retention", null, null, round(cost * 35, 2),
                round(cost / 0.46 / 30, 1), retentionDays, null, cost, savings,
                labels(projectId, "observability", "retention", retentionDays + "d"));
        res(name, "LOGGING_BUCKET", projectId, "observability", region, "", "ACTIVE",
                null, null, null, null, cost, retentionDays + "-day retention",
                "Retention set to " + retentionDays + " days for all log severities",
                "Route debug/info logs to a 7-day bucket, keep audit logs at 30 days",
                savings, "log-retention");
    }

    private void detail(String name, String type, String service, String projectId, String usecase,
                        String region, String zone, String status, String machine,
                        Double vCpu, Double memoryGb, Double sizeGb, Double dailyIngestGb,
                        Integer retentionDays, Double accessPct, double cost, double savings,
                        Map<String, String> labels) {
        ProjectInfo project = projects.get(projectId);
        inventoryDetails.add(new ResourceDetail(
                slug(name),
                name,
                service,
                type,
                projectId,
                project == null ? projectId : project.name(),
                project == null ? "unknown" : project.environment(),
                usecase,
                region == null ? "" : region,
                zone == null ? "" : zone,
                status,
                machine == null ? "" : machine,
                vCpu,
                memoryGb,
                sizeGb,
                dailyIngestGb,
                retentionDays,
                accessPct,
                round(cost, 2),
                round(savings, 2),
                labels
        ));
    }

    private Map<String, String> labels(String projectId, String usecase, String... extra) {
        ProjectInfo project = projects.get(projectId);
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("env", project == null ? "unknown" : project.environment());
        labels.put("usecase", usecase);
        labels.put("owner", project == null ? "unassigned" : slug(project.owner()));
        labels.put("cost-center", project == null ? "unknown" : project.costCenter());
        for (int i = 0; i + 1 < extra.length; i += 2) {
            labels.put(extra[i], extra[i + 1]);
        }
        return Collections.unmodifiableMap(labels);
    }

    private static MachineSpec machineSpec(String machine) {
        if (machine == null || machine.isBlank()) {
            return new MachineSpec(0, 0);
        }
        return switch (machine) {
            case "e2-micro" -> new MachineSpec(2, 1);
            case "e2-small" -> new MachineSpec(2, 2);
            case "e2-medium" -> new MachineSpec(2, 4);
            case "a2-highgpu-1g" -> new MachineSpec(12, 85);
            case "a2-highgpu-2g" -> new MachineSpec(24, 170);
            case "a2-highgpu-4g" -> new MachineSpec(48, 340);
            default -> {
                String[] parts = machine.split("-");
                try {
                    double cpu = Double.parseDouble(parts[parts.length - 1]);
                    String family = parts.length >= 3 ? parts[1] : "standard";
                    double memory = switch (family) {
                        case "highmem" -> cpu * 8;
                        case "highcpu" -> cpu;
                        default -> cpu * 4;
                    };
                    yield new MachineSpec(cpu, memory);
                } catch (NumberFormatException ex) {
                    yield new MachineSpec(0, 0);
                }
            }
        };
    }

    private static MachineSpec sqlSpec(double monthlyCost) {
        if (monthlyCost >= 1200) {
            return new MachineSpec(8, 52);
        }
        if (monthlyCost >= 900) {
            return new MachineSpec(4, 26);
        }
        if (monthlyCost >= 600) {
            return new MachineSpec(4, 16);
        }
        if (monthlyCost >= 300) {
            return new MachineSpec(2, 8);
        }
        return new MachineSpec(1, 4);
    }

    private static String machineFamily(String machine) {
        if (machine == null || machine.isBlank()) {
            return "unknown";
        }
        String[] parts = machine.split("-");
        return parts.length >= 2 ? parts[0] + "-" + parts[1] : machine;
    }

    private static String regionOf(String zone) {
        return zone == null || zone.length() <= 2 ? "" : zone.substring(0, zone.length() - 2);
    }

    private List<ResourceDetail> detailsFrom(List<Resource> source) {
        List<ResourceDetail> details = new ArrayList<>();
        for (Resource resource : source) {
            String service = switch (resource.type()) {
                case "VM", "DISK", "SNAPSHOT" -> "Compute Engine";
                case "BUCKET" -> "Cloud Storage";
                case "CLOUD_SQL" -> "Cloud SQL";
                case "LOGGING_BUCKET" -> "Cloud Logging";
                default -> null;
            };
            if (service == null) {
                continue;
            }
            MachineSpec spec = "CLOUD_SQL".equals(resource.type())
                    ? sqlSpec(resource.monthlyCost())
                    : "VM".equals(resource.type())
                        ? machineSpec(resource.machineType())
                        : new MachineSpec(0, 0);
            Double sizeGb = switch (resource.type()) {
                case "BUCKET", "DISK" -> parseSizeGb(resource.machineType());
                case "SNAPSHOT" -> round(resource.monthlyCost() * 8, 2);
                case "LOGGING_BUCKET" -> round(resource.monthlyCost() * 35, 2);
                case "CLOUD_SQL" -> round(resource.monthlyCost() * 0.30, 2);
                default -> null;
            };
            Integer retention = "LOGGING_BUCKET".equals(resource.type())
                    ? parseRetention(resource.machineType())
                    : null;
            Double dailyIngest = "LOGGING_BUCKET".equals(resource.type())
                    ? round(resource.monthlyCost() / 0.46 / 30, 1)
                    : null;
            details.add(new ResourceDetail(
                    resource.id(),
                    resource.name(),
                    service,
                    resource.type(),
                    resource.projectId(),
                    resource.projectName(),
                    resource.environment(),
                    resource.usecase(),
                    resource.region(),
                    resource.zone(),
                    resource.status(),
                    resource.machineType(),
                    spec.vCpu() > 0 ? spec.vCpu() : null,
                    spec.memoryGb() > 0 ? spec.memoryGb() : null,
                    sizeGb,
                    dailyIngest,
                    retention,
                    resource.diskUsedPct(),
                    resource.monthlyCost(),
                    resource.potentialSavings(),
                    labels(resource.projectId(), resource.usecase())
            ));
        }
        return List.copyOf(details);
    }

    private static Double parseSizeGb(String value) {
        if (value == null) {
            return null;
        }
        Matcher matcher = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*(TB|GB)", Pattern.CASE_INSENSITIVE)
                .matcher(value);
        if (!matcher.find()) {
            return null;
        }
        double amount = Double.parseDouble(matcher.group(1));
        return "TB".equalsIgnoreCase(matcher.group(2)) ? amount * 1000 : amount;
    }

    private static Integer parseRetention(String value) {
        if (value == null) {
            return null;
        }
        Matcher matcher = Pattern.compile("(\\d+)-day").matcher(value);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : null;
    }

    private record MachineSpec(double vCpu, double memoryGb) {
    }

    private void res(String name, String type, String projectId, String usecase, String region, String zone,
                     String status, Double cpu, Double memory, Double disk, Integer lastActive,
                     double cost, String machine, String finding, String recommendation,
                     double savings, String ruleId) {
        ProjectInfo project = projects.get(projectId);
        resources.add(new Resource(
                slug(name),
                name,
                type,
                projectId,
                project.name(),
                project.environment(),
                usecase,
                region,
                zone == null ? "" : zone,
                status,
                cpu,
                memory,
                disk,
                lastActive,
                cost,
                machine,
                finding,
                recommendation,
                round(savings, 2),
                ruleId
        ));
    }

    private static String slug(String value) {
        return value.toLowerCase().replaceAll("[^a-z0-9]+", "-");
    }
}
