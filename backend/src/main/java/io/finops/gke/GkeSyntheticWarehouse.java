package io.finops.gke;

import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Deterministic GKE inventory used when no Cloud Monitoring credentials are
 * configured. It mirrors the project, environment and use case topology of the
 * billing warehouse so the drill-down shows the same names in both places.
 */
@Component
public class GkeSyntheticWarehouse {

    private static final Map<String, String> PROJECT_NAMES = Map.of(
            "ecom-prod-core", "Commerce Core Platform",
            "ecom-prod-data", "Commerce Data Platform",
            "ecom-prod-ml", "ML & Personalisation",
            "ecom-prod-shared", "Shared Platform Services",
            "ecom-dr", "Disaster Recovery",
            "ecom-staging", "Staging Environment",
            "ecom-dev", "Development Sandbox",
            "ecom-test", "Integration Testing"
    );

    private static final String[] NODE_SUFFIXES = {
            "6f2a", "91c8", "b47d", "3e05", "d8c1", "27ab", "f5e9", "08c4",
            "a13f", "c6d7", "4b82", "e90d", "57fa", "bc31", "2d6e", "84a9"
    };

    private final GkeProperties properties;

    public GkeSyntheticWarehouse(GkeProperties properties) {
        this.properties = properties;
    }

    private record PodTemplate(
            String workload,
            String namespace,
            String usecase,
            int replicas,
            int containers,
            double cpuRequest,
            double memoryRequestGb,
            double cpuUsage,
            double memoryUsageGb
    ) {
    }

    private record PoolSpec(
            String cluster,
            String nodePool,
            String projectId,
            String environment,
            String machineType,
            int nodes,
            List<PodTemplate> templates
    ) {
    }

    public GkeSnapshot generate() {
        List<GkeUsageCalculator.PodSample> pods = new ArrayList<>();
        List<GkeUsageCalculator.NodeSample> nodes = new ArrayList<>();
        int suffix = 0;

        for (PoolSpec pool : pools()) {
            String projectName = PROJECT_NAMES.getOrDefault(pool.projectId(), pool.projectId());
            List<String> nodeNames = new ArrayList<>();
            for (int i = 0; i < pool.nodes(); i++) {
                String name = pool.nodePool() + "-" + NODE_SUFFIXES[(suffix + i) % NODE_SUFFIXES.length];
                nodeNames.add(name);
                NodePricing.Machine machine = NodePricing.parse(pool.machineType(), 0, 0);
                nodes.add(new GkeUsageCalculator.NodeSample(
                        name,
                        pool.cluster(),
                        pool.nodePool(),
                        pool.projectId(),
                        projectName,
                        pool.environment(),
                        zone(pool.cluster(), i),
                        pool.machineType(),
                        NodePricing.round(machine.cores() * 0.94, 2),
                        NodePricing.round(machine.memoryGb() * 0.90, 2),
                        0
                ));
            }
            suffix += pool.nodes();

            int replicaIndex = 0;
            for (PodTemplate template : pool.templates()) {
                String hash = Integer.toHexString(Math.abs((template.workload() + pool.cluster()).hashCode()) % 0xffff)
                        .replace("-", "");
                hash = (hash + "0000").substring(0, 5);
                for (int replica = 0; replica < template.replicas(); replica++) {
                    String node = nodeNames.get(replicaIndex % nodeNames.size());
                    replicaIndex++;
                    pods.add(new GkeUsageCalculator.PodSample(
                            template.workload() + "-" + hash + "-" + replica,
                            template.namespace(),
                            pool.cluster(),
                            node,
                            pool.nodePool(),
                            pool.projectId(),
                            projectName,
                            pool.environment(),
                            template.usecase(),
                            template.workload(),
                            template.containers(),
                            template.cpuUsage(),
                            template.memoryUsageGb(),
                            template.cpuRequest(),
                            template.memoryRequestGb()
                    ));
                }
            }
        }

        GkeUsageCalculator.Result result = GkeUsageCalculator.build(pods, nodes, properties.getPricing());
        List<GkePodUsage> podRows = result.pods();
        List<GkeNodeUsage> nodeRows = result.nodes();
        return new GkeSnapshot(podRows, nodeRows, Instant.now(), "synthetic", properties.getWindowMinutes());
    }

    private static String zone(String cluster, int index) {
        String[] zones = cluster.contains("euwest1")
                ? new String[]{"eu-west1-a", "eu-west1-b", "eu-west1-c"}
                : new String[]{"eu-west2-a", "eu-west2-b", "eu-west2-c"};
        return zones[index % zones.length];
    }

    private static List<PoolSpec> pools() {
        return List.of(
                new PoolSpec("gke-ecom-prod-euwest2", "core-pool", "ecom-prod-core", "production",
                        "n2-standard-8", 2, List.of(
                        new PodTemplate("checkout-api", "checkout", "checkout", 5, 2, 1.0, 2.0, 0.62, 1.55),
                        new PodTemplate("payments-worker", "payments", "payments", 2, 1, 1.5, 3.0, 0.45, 1.20),
                        new PodTemplate("storefront-web", "storefront", "storefront", 4, 1, 0.75, 1.5, 0.52, 0.95),
                        new PodTemplate("cart-api", "cart", "cart", 2, 1, 0.5, 1.0, 0.02, 0.08),
                        new PodTemplate("search-indexer", "catalogue", "catalogue", 2, 1, 1.0, 2.0, 0.30, 0.90)
                )),
                new PoolSpec("gke-ecom-prod-euwest2", "data-pool", "ecom-prod-data", "production",
                        "n2-highmem-8", 3, List.of(
                        new PodTemplate("streaming-ingest", "streaming-ingest", "streaming-ingest", 4, 1, 2.0, 8.0, 1.10, 5.40),
                        new PodTemplate("etl-runner", "etl-pipeline", "etl-pipeline", 2, 2, 1.5, 6.0, 0.35, 1.20),
                        new PodTemplate("analytics-api", "analytics", "analytics", 2, 1, 1.0, 2.0, 0.40, 0.90)
                )),
                new PoolSpec("gke-ecom-prod-euwest2", "ml-pool", "ecom-prod-ml", "production",
                        "a2-highgpu-1g", 3, List.of(
                        new PodTemplate("recommendation-server", "recommendations", "recommendations", 3, 1, 4.0, 16.0, 0.90, 6.50),
                        new PodTemplate("feature-extractor", "feature-store", "feature-store", 2, 1, 2.0, 8.0, 0.40, 3.20),
                        new PodTemplate("ranking-server", "search-ranking", "search-ranking", 1, 1, 3.0, 12.0, 0.60, 5.00)
                )),
                new PoolSpec("gke-ecom-prod-euwest2", "shared-pool", "ecom-prod-shared", "production",
                        "e2-standard-4", 2, List.of(
                        new PodTemplate("otel-collector", "observability", "observability", 2, 1, 0.5, 1.0, 0.12, 0.40),
                        new PodTemplate("egress-proxy", "networking", "networking", 2, 1, 0.3, 0.5, 0.04, 0.12),
                        new PodTemplate("ci-runner", "ci-cd", "ci-cd", 1, 1, 1.0, 2.0, 0.05, 0.10)
                )),
                new PoolSpec("gke-ecom-dr-euwest1", "dr-pool", "ecom-dr", "production",
                        "n2-standard-8", 2, List.of(
                        new PodTemplate("warm-standby-api", "warm-standby", "warm-standby", 2, 1, 2.0, 4.0, 0.10, 0.35)
                )),
                new PoolSpec("gke-ecom-staging-euwest2", "staging-pool", "ecom-staging", "staging",
                        "e2-standard-4", 4, List.of(
                        new PodTemplate("staging-web", "pre-prod-validation", "pre-prod-validation", 2, 1, 0.5, 1.0, 0.06, 0.20),
                        new PodTemplate("staging-worker", "integration-tests", "integration-tests", 1, 1, 0.5, 1.0, 0.03, 0.10)
                )),
                new PoolSpec("gke-ecom-dev-euwest2", "dev-pool", "ecom-dev", "development",
                        "e2-standard-4", 2, List.of(
                        new PodTemplate("preview-app", "feature-dev", "feature-dev", 3, 1, 0.5, 1.0, 0.02, 0.08),
                        new PodTemplate("notebook-proxy", "sandbox", "sandbox", 1, 1, 1.0, 2.0, 0.03, 0.15)
                )),
                new PoolSpec("gke-ecom-test-euwest2", "test-pool", "ecom-test", "test",
                        "e2-standard-4", 2, List.of(
                        new PodTemplate("e2e-runner", "e2e-tests", "e2e-tests", 2, 1, 0.75, 1.5, 0.18, 0.60),
                        new PodTemplate("perf-runner", "load-testing", "load-testing", 1, 1, 0.5, 1.0, 0.09, 0.20)
                ))
        );
    }
}
