package io.finops.gke;

import com.google.api.gax.rpc.ApiException;
import com.google.cloud.monitoring.v3.MetricServiceClient;
import com.google.monitoring.v3.Aggregation;
import com.google.monitoring.v3.ListTimeSeriesRequest;
import com.google.monitoring.v3.Point;
import com.google.monitoring.v3.ProjectName;
import com.google.monitoring.v3.TimeInterval;
import com.google.monitoring.v3.TimeSeries;
import com.google.monitoring.v3.TypedValue;
import com.google.protobuf.Duration;
import com.google.protobuf.Timestamp;
import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Pulls Kubernetes pod and node telemetry from the Cloud Monitoring API.
 *
 * <p>Four container metrics are read over the scan window — CPU usage, memory
 * usage, CPU requests and memory requests — plus the node allocatable capacity.
 * Series are aggregated per pod and per node in memory. Credentials come from
 * Application Default Credentials, so on GKE the pod uses Workload Identity and
 * needs the {@code roles/monitoring.viewer} role on the observed projects.</p>
 */
@Component
public class MonitoringGkeLoader {

    private static final Logger log = LoggerFactory.getLogger(MonitoringGkeLoader.class);

    private static final String CONTAINER_FILTER = "resource.type=\"k8s_container\"";
    private static final String NODE_FILTER = "resource.type=\"k8s_node\"";

    private static final String CPU_USAGE = "kubernetes.io/container/cpu/core_usage_time";
    private static final String MEMORY_USAGE = "kubernetes.io/container/memory/used_bytes";
    private static final String CPU_REQUEST = "kubernetes.io/container/cpu/request_cores";
    private static final String MEMORY_REQUEST = "kubernetes.io/container/memory/request_bytes";
    private static final String NODE_ALLOCATABLE_CPU = "kubernetes.io/node/cpu/allocatable_cores";
    private static final String NODE_ALLOCATABLE_MEMORY = "kubernetes.io/node/memory/allocatable_bytes";

    private static final double BYTES_PER_GB = 1_073_741_824.0;

    private final GkeProperties properties;
    private final Supplier<MetricServiceClient> clientFactory;
    private volatile MetricServiceClient client;

    @Autowired
    public MonitoringGkeLoader(GkeProperties properties) {
        this(properties, () -> {
            try {
                return MetricServiceClient.create();
            } catch (IOException ex) {
                throw new UncheckedIOException("Could not create the Cloud Monitoring client", ex);
            }
        });
    }

    /** Test seam: lets callers inject a pre-configured Monitoring client. */
    MonitoringGkeLoader(GkeProperties properties, Supplier<MetricServiceClient> clientFactory) {
        this.properties = properties;
        this.clientFactory = clientFactory;
    }

    public boolean enabled() {
        return properties.monitoringEnabled();
    }

    public GkeSnapshot load() {
        List<String> projectIds = properties.getProjectIds().stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .toList();
        if (projectIds.isEmpty()) {
            throw new IllegalStateException(
                    "No GKE projects configured. Set finops.gke.project-ids or FINOPS_GKE_PROJECT_IDS.");
        }

        int windowMinutes = Math.max(10, properties.getWindowMinutes());
        long endMillis = System.currentTimeMillis();
        long startMillis = endMillis - windowMinutes * 60_000L;

        MetricServiceClient monitoring = client();
        Map<String, PodAccumulator> pods = new LinkedHashMap<>();
        Map<String, NodeAccumulator> nodes = new LinkedHashMap<>();

        for (String projectId : projectIds) {
            collectContainers(monitoring, projectId, CPU_USAGE, Aggregation.Aligner.ALIGN_RATE,
                    startMillis, endMillis, windowMinutes, pods, (pod, value) -> pod.cpuCores += value);
            collectContainers(monitoring, projectId, MEMORY_USAGE, Aggregation.Aligner.ALIGN_MEAN,
                    startMillis, endMillis, windowMinutes, pods,
                    (pod, value) -> pod.memoryGb += value / BYTES_PER_GB);
            collectContainers(monitoring, projectId, CPU_REQUEST, Aggregation.Aligner.ALIGN_MAX,
                    startMillis, endMillis, windowMinutes, pods, (pod, value) -> pod.cpuRequestCores += value);
            collectContainers(monitoring, projectId, MEMORY_REQUEST, Aggregation.Aligner.ALIGN_MAX,
                    startMillis, endMillis, windowMinutes, pods,
                    (pod, value) -> pod.memoryRequestGb += value / BYTES_PER_GB);
            collectNodes(monitoring, projectId, startMillis, endMillis, windowMinutes, nodes);
        }

        if (pods.isEmpty()) {
            throw new IllegalStateException(
                    "Cloud Monitoring returned no pod series for the last " + windowMinutes
                            + " minutes. Check the project ids and that the metrics scope covers them.");
        }

        List<GkeUsageCalculator.PodSample> podSamples = pods.values().stream()
                .map(PodAccumulator::toSample)
                .toList();
        List<GkeUsageCalculator.NodeSample> nodeSamples = nodes.values().stream()
                .map(NodeAccumulator::toSample)
                .toList();

        GkeUsageCalculator.Result result = GkeUsageCalculator.build(
                podSamples, nodeSamples, properties.getPricing());
        List<GkePodUsage> podRows = result.pods();
        List<GkeNodeUsage> nodeRows = result.nodes();
        log.info("Cloud Monitoring scan collected {} pods and {} nodes over {} minutes",
                podRows.size(), nodeRows.size(), windowMinutes);
        return new GkeSnapshot(podRows, nodeRows, Instant.now(), "monitoring", windowMinutes);
    }

    // ------------------------------------------------------------------
    // Container metrics
    // ------------------------------------------------------------------

    private void collectContainers(MetricServiceClient monitoring,
                                   String projectId,
                                   String metricType,
                                   Aggregation.Aligner aligner,
                                   long startMillis,
                                   long endMillis,
                                   int windowMinutes,
                                   Map<String, PodAccumulator> pods,
                                   MetricConsumer consumer) {
        String filter = "metric.type=\"" + metricType + "\" AND " + CONTAINER_FILTER;
        try {
            for (TimeSeries series : query(monitoring, projectId, filter, aligner, startMillis, endMillis,
                    windowMinutes)) {
                Map<String, String> resource = series.getResource().getLabelsMap();
                String podName = label(resource, "pod_name");
                if (podName.isBlank()) {
                    continue;
                }
                String cluster = label(resource, "cluster_name");
                String namespace = label(resource, "namespace_name");
                String nodeName = label(resource, "node_name");
                String key = projectId + "|" + cluster + "|" + namespace + "|" + podName;
                PodAccumulator accumulator = pods.computeIfAbsent(key, ignored -> new PodAccumulator(
                        projectId, cluster, namespace, podName, nodeName,
                        environment(cluster), usecase(namespace)));
                series.getMetric().getLabelsMap().forEach((name, value) -> {
                    if ("container_name".equals(name) && !value.isBlank()) {
                        accumulator.containers.add(value);
                    }
                });
                Double value = averageValue(series);
                if (value != null) {
                    consumer.accept(accumulator, value);
                }
            }
        } catch (ApiException ex) {
            log.warn("Cloud Monitoring query failed for {} on {}: {}", metricType, projectId, ex.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Node metrics
    // ------------------------------------------------------------------

    private void collectNodes(MetricServiceClient monitoring,
                              String projectId,
                              long startMillis,
                              long endMillis,
                              int windowMinutes,
                              Map<String, NodeAccumulator> nodes) {
        readNodeMetric(monitoring, projectId, NODE_ALLOCATABLE_CPU, startMillis, endMillis, windowMinutes, nodes,
                (node, value) -> node.allocatableCpuCores = value);
        readNodeMetric(monitoring, projectId, NODE_ALLOCATABLE_MEMORY, startMillis, endMillis, windowMinutes, nodes,
                (node, value) -> node.allocatableMemoryGb = value / BYTES_PER_GB);
    }

    private void readNodeMetric(MetricServiceClient monitoring,
                                String projectId,
                                String metricType,
                                long startMillis,
                                long endMillis,
                                int windowMinutes,
                                Map<String, NodeAccumulator> nodes,
                                NodeConsumer consumer) {
        String filter = "metric.type=\"" + metricType + "\" AND " + NODE_FILTER;
        try {
            for (TimeSeries series : query(monitoring, projectId, filter, Aggregation.Aligner.ALIGN_MAX,
                    startMillis, endMillis, windowMinutes)) {
                Map<String, String> resource = series.getResource().getLabelsMap();
                String nodeName = label(resource, "node_name");
                if (nodeName.isBlank()) {
                    continue;
                }
                String cluster = label(resource, "cluster_name");
                String key = projectId + "|" + cluster + "|" + nodeName;
                NodeAccumulator accumulator = nodes.computeIfAbsent(key, ignored -> new NodeAccumulator(
                        projectId, cluster, nodeName, environment(cluster)));
                Double value = averageValue(series);
                if (value != null) {
                    consumer.accept(accumulator, value);
                }
            }
        } catch (ApiException ex) {
            log.warn("Cloud Monitoring node query failed for {} on {}: {}", metricType, projectId, ex.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Query plumbing
    // ------------------------------------------------------------------

    private List<TimeSeries> query(MetricServiceClient monitoring,
                                   String projectId,
                                   String filter,
                                   Aggregation.Aligner aligner,
                                   long startMillis,
                                   long endMillis,
                                   int windowMinutes) {
        ListTimeSeriesRequest request = ListTimeSeriesRequest.newBuilder()
                .setName(ProjectName.of(projectId).toString())
                .setFilter(filter)
                .setInterval(TimeInterval.newBuilder()
                        .setStartTime(timestamp(startMillis))
                        .setEndTime(timestamp(endMillis))
                        .build())
                .setAggregation(Aggregation.newBuilder()
                        .setAlignmentPeriod(Duration.newBuilder()
                                .setSeconds(Math.min(windowMinutes, 60) * 60L)
                                .build())
                        .setPerSeriesAligner(aligner)
                        .build())
                .setView(ListTimeSeriesRequest.TimeSeriesView.FULL)
                .build();
        List<TimeSeries> series = new ArrayList<>();
        monitoring.listTimeSeries(request).iterateAll().forEach(series::add);
        return series;
    }

    private static Timestamp timestamp(long millis) {
        return Timestamp.newBuilder().setSeconds(millis / 1000).build();
    }

    private static Double averageValue(TimeSeries series) {
        double sum = 0;
        int count = 0;
        for (Point point : series.getPointsList()) {
            TypedValue value = point.getValue();
            if (value.hasDoubleValue()) {
                sum += value.getDoubleValue();
                count++;
            } else if (value.hasInt64Value()) {
                sum += value.getInt64Value();
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    private static String label(Map<String, String> labels, String key) {
        String value = labels.get(key);
        return value == null ? "" : value;
    }

    private String environment(String cluster) {
        Map<String, String> configured = properties.getLabels().getClusterEnvironments();
        if (configured.containsKey(cluster)) {
            return configured.get(cluster);
        }
        String name = cluster.toLowerCase(Locale.ROOT);
        if (name.contains("staging") || name.contains("stage")) {
            return "staging";
        }
        if (name.contains("dev")) {
            return "development";
        }
        if (name.contains("test") || name.contains("qa")) {
            return "test";
        }
        return "production";
    }

    private String usecase(String namespace) {
        Map<String, String> configured = properties.getLabels().getNamespaceUsecases();
        if (configured.containsKey(namespace)) {
            return configured.get(namespace);
        }
        if (namespace == null || namespace.isBlank()) {
            return "unknown";
        }
        // Namespaces are often suffixed per environment: checkout-staging -> checkout.
        return namespace.replaceAll("-(staging|dev|test|prod)$", "");
    }

    private MetricServiceClient client() {
        MetricServiceClient current = client;
        if (current == null) {
            synchronized (this) {
                current = client;
                if (current == null) {
                    current = clientFactory.get();
                    client = current;
                }
            }
        }
        return current;
    }

    @PreDestroy
    void close() {
        MetricServiceClient current = client;
        if (current != null) {
            current.close();
        }
    }

    @FunctionalInterface
    private interface MetricConsumer {
        void accept(PodAccumulator pod, double value);
    }

    @FunctionalInterface
    private interface NodeConsumer {
        void accept(NodeAccumulator node, double value);
    }

    static final class PodAccumulator {
        private final String projectId;
        private final String cluster;
        private final String namespace;
        private final String podName;
        private final String nodeName;
        private final String environment;
        private final String usecase;
        private final Set<String> containers = new LinkedHashSet<>();
        private double cpuCores;
        private double memoryGb;
        private double cpuRequestCores;
        private double memoryRequestGb;

        private PodAccumulator(String projectId, String cluster, String namespace, String podName,
                               String nodeName, String environment, String usecase) {
            this.projectId = projectId;
            this.cluster = cluster;
            this.namespace = namespace;
            this.podName = podName;
            this.nodeName = nodeName;
            this.environment = environment;
            this.usecase = usecase;
        }

        GkeUsageCalculator.PodSample toSample() {
            return new GkeUsageCalculator.PodSample(
                    podName,
                    namespace,
                    cluster,
                    nodeName,
                    "default",
                    projectId,
                    projectId,
                    environment,
                    usecase,
                    workload(podName),
                    Math.max(1, containers.size()),
                    cpuCores,
                    memoryGb,
                    cpuRequestCores,
                    memoryRequestGb
            );
        }

        private static String workload(String podName) {
            // Deployment pods are <workload>-<replicaset hash>-<index>.
            return podName.replaceAll("-[a-z0-9]{5,10}-[a-z0-9]{5}$", "");
        }
    }

    static final class NodeAccumulator {
        private final String projectId;
        private final String cluster;
        private final String nodeName;
        private final String environment;
        private double allocatableCpuCores;
        private double allocatableMemoryGb;

        private NodeAccumulator(String projectId, String cluster, String nodeName, String environment) {
            this.projectId = projectId;
            this.cluster = cluster;
            this.nodeName = nodeName;
            this.environment = environment;
        }

        GkeUsageCalculator.NodeSample toSample() {
            return new GkeUsageCalculator.NodeSample(
                    nodeName,
                    cluster,
                    "default",
                    projectId,
                    projectId,
                    environment,
                    "",
                    "",
                    allocatableCpuCores,
                    allocatableMemoryGb,
                    0
            );
        }
    }
}
