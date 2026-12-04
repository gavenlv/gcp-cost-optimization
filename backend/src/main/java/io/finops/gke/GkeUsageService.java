package io.finops.gke;

import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Owns the GKE telemetry snapshot and turns it into the two questions the UI
 * asks: which use case wastes money, and why is node capacity idle.
 *
 * <p>The scan runs hourly (configurable). A failed Cloud Monitoring pull keeps
 * the previous snapshot, so the page never goes blank.</p>
 */
@Service
public class GkeUsageService {

    private static final Logger log = LoggerFactory.getLogger(GkeUsageService.class);

    private static final Set<String> DIMENSIONS =
            Set.of("usecase", "environment", "project", "cluster", "namespace");

    private final GkeProperties properties;
    private final MonitoringGkeLoader loader;
    private final GkeSyntheticWarehouse synthetic;

    private final Object monitor = new Object();
    private final AtomicReference<GkeSnapshot> snapshot = new AtomicReference<>();
    private final AtomicReference<Status> status = new AtomicReference<>();

    public GkeUsageService(GkeProperties properties,
                           MonitoringGkeLoader loader,
                           GkeSyntheticWarehouse synthetic) {
        this.properties = properties;
        this.loader = loader;
        this.synthetic = synthetic;
    }

    public record GkeQuery(
            Set<String> projects,
            Set<String> environments,
            Set<String> usecases,
            Set<String> clusters,
            Set<String> namespaces,
            String dimension,
            String sort,
            String direction,
            String q
    ) {
    }

    public record Summary(
            String source,
            Instant capturedAt,
            Instant nextScanAt,
            long scanIntervalSeconds,
            int windowMinutes,
            int pods,
            int nodes,
            int clusters,
            int namespaces,
            int idleNodes,
            int idlePods,
            int overProvisionedPods,
            double avgCpuUtilPct,
            double avgMemoryUtilPct,
            double requestedCpuUtilPct,
            double requestedMemoryUtilPct,
            double monthlyNodeCost,
            double monthlyPodCost,
            double wastedMonthlyCost,
            String topWasteUsecase,
            double topWasteUsecaseMonthlyCost
    ) {
    }

    public record Group(
            String key,
            String label,
            String environment,
            String usecase,
            String projectId,
            String projectName,
            String cluster,
            String namespace,
            int pods,
            int nodes,
            int idlePods,
            double cpuCores,
            double memoryGb,
            double cpuRequestCores,
            double memoryRequestGb,
            double cpuUtilPct,
            double memoryUtilPct,
            double monthlyCost,
            double wastedMonthlyCost
    ) {
    }

    public record Overview(Summary summary, String dimension, List<Group> groups) {
    }

    public record PodsResult(int total, List<GkePodUsage> items) {
    }

    public record NodesResult(int total, int idleNodes, int emptyNodes, double wastedMonthlyCost,
                              List<GkeNodeUsage> items) {
    }

    public record Status(
            String source,
            String configuredSource,
            boolean enabled,
            Instant lastScan,
            Instant lastAttempt,
            String lastError,
            long durationMs,
            long scanIntervalSeconds,
            int windowMinutes,
            int pods,
            int nodes
    ) {
    }

    // ------------------------------------------------------------------
    // Scan lifecycle
    // ------------------------------------------------------------------

    @PostConstruct
    void initialize() {
        GkeSnapshot initial = synthetic.generate();
        snapshot.set(initial);
        Instant now = Instant.now();
        status.set(new Status(initial.source(), properties.getSource(), loader.enabled(),
                now, now, null, 0, properties.getScanIntervalSeconds(), initial.windowMinutes(),
                initial.pods().size(), initial.nodes().size()));
        if (loader.enabled()) {
            // Do not block startup on credential discovery: serve synthetic data
            // immediately and swap in the Monitoring pull when it lands.
            Thread.ofVirtual().name("gke-initial-scan").start(this::refresh);
        }
    }

    public Status refresh() {
        synchronized (monitor) {
            Instant attempt = Instant.now();
            long started = System.nanoTime();
            Status previous = status.get();
            try {
                GkeSnapshot next = loader.enabled() ? loader.load() : synthetic.generate();
                snapshot.set(next);
                long duration = (System.nanoTime() - started) / 1_000_000;
                Status status = new Status(next.source(), properties.getSource(), loader.enabled(),
                        next.capturedAt(), attempt, null, duration,
                        properties.getScanIntervalSeconds(), next.windowMinutes(),
                        next.pods().size(), next.nodes().size());
                this.status.set(status);
                return status;
            } catch (RuntimeException ex) {
                long duration = (System.nanoTime() - started) / 1_000_000;
                log.error("GKE scan failed; keeping the previous snapshot: {}", ex.getMessage(), ex);
                GkeSnapshot current = snapshot.get();
                Status status = new Status(
                        current == null ? "synthetic" : current.source(),
                        properties.getSource(),
                        loader.enabled(),
                        previous == null ? null : previous.lastScan(),
                        attempt,
                        ex.getMessage(),
                        duration,
                        properties.getScanIntervalSeconds(),
                        properties.getWindowMinutes(),
                        current == null ? 0 : current.pods().size(),
                        current == null ? 0 : current.nodes().size()
                );
                this.status.set(status);
                return status;
            }
        }
    }

    /** Hourly by default: average CPU and memory per pod and per node over the window. */
    @Scheduled(
            fixedDelayString = "${finops.gke.scan-interval-seconds:3600}000",
            initialDelayString = "${finops.gke.scan-interval-seconds:3600}000"
    )
    public void scheduledScan() {
        refresh();
    }

    public Status status() {
        Status current = status.get();
        if (current == null) {
            return new Status("synthetic", properties.getSource(), loader.enabled(),
                    null, null, null, 0, properties.getScanIntervalSeconds(),
                    properties.getWindowMinutes(), 0, 0);
        }
        return current;
    }

    // ------------------------------------------------------------------
    // Reporting
    // ------------------------------------------------------------------

    public Overview overview(GkeQuery query) {
        GkeSnapshot current = snapshot.get();
        List<GkePodUsage> pods = filterPods(current.pods(), query);
        Set<String> nodeKeys = pods.stream()
                .map(pod -> pod.cluster() + "|" + pod.node())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<GkeNodeUsage> nodes = filterNodes(current.nodes(), query, nodeKeys);

        String dimension = normaliseDimension(query.dimension());
        Map<String, GroupAccumulator> groups = aggregate(pods, dimension);
        List<Group> rows = new ArrayList<>();
        for (GroupAccumulator accumulator : groups.values()) {
            rows.add(accumulator.toGroup());
        }
        rows.sort(groupComparator(query.sort(), query.direction()));

        Summary summary = summarise(current, pods, nodes, groups, properties.getScanIntervalSeconds());
        return new Overview(summary, dimension, List.copyOf(rows));
    }

    public PodsResult pods(GkeQuery query) {
        List<GkePodUsage> pods = new ArrayList<>(filterPods(snapshot.get().pods(), query));
        pods.sort(podComparator(query.sort(), query.direction()));
        return new PodsResult(pods.size(), List.copyOf(pods));
    }

    public NodesResult nodes(GkeQuery query) {
        GkeSnapshot current = snapshot.get();
        List<GkePodUsage> pods = filterPods(current.pods(), query);
        Set<String> nodeKeys = pods.stream()
                .map(pod -> pod.cluster() + "|" + pod.node())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<GkeNodeUsage> nodes = new ArrayList<>(filterNodes(current.nodes(), query, nodeKeys));
        nodes.sort(nodeComparator(query.sort(), query.direction()));
        int idle = (int) nodes.stream().filter(node -> !"healthy".equals(node.idleReason())).count();
        int empty = (int) nodes.stream().filter(node -> "empty-node".equals(node.idleReason())).count();
        double wasted = nodes.stream().mapToDouble(GkeNodeUsage::wastedMonthlyCost).sum();
        return new NodesResult(nodes.size(), idle, empty, round(wasted, 2), List.copyOf(nodes));
    }

    // ------------------------------------------------------------------
    // Filtering
    // ------------------------------------------------------------------

    private static List<GkePodUsage> filterPods(List<GkePodUsage> source, GkeQuery query) {
        Set<String> projects = normalise(query.projects());
        Set<String> environments = normalise(query.environments());
        Set<String> usecases = normalise(query.usecases());
        Set<String> clusters = normalise(query.clusters());
        Set<String> namespaces = normalise(query.namespaces());
        String text = query.q() == null ? "" : query.q().trim().toLowerCase(Locale.ROOT);

        return source.stream()
                .filter(pod -> projects.isEmpty() || projects.contains(lower(pod.projectId())))
                .filter(pod -> environments.isEmpty() || environments.contains(lower(pod.environment())))
                .filter(pod -> usecases.isEmpty() || usecases.contains(lower(pod.usecase())))
                .filter(pod -> clusters.isEmpty() || clusters.contains(lower(pod.cluster())))
                .filter(pod -> namespaces.isEmpty() || namespaces.contains(lower(pod.namespace())))
                .filter(pod -> text.isEmpty()
                        || lower(pod.name()).contains(text)
                        || lower(pod.workload()).contains(text)
                        || lower(pod.usecase()).contains(text)
                        || lower(pod.namespace()).contains(text)
                        || lower(pod.node()).contains(text))
                .toList();
    }

    private static List<GkeNodeUsage> filterNodes(List<GkeNodeUsage> source, GkeQuery query, Set<String> nodeKeys) {
        Set<String> projects = normalise(query.projects());
        Set<String> environments = normalise(query.environments());
        Set<String> clusters = normalise(query.clusters());
        boolean narrowed = !normalise(query.usecases()).isEmpty() || !normalise(query.namespaces()).isEmpty();

        return source.stream()
                .filter(node -> projects.isEmpty() || projects.contains(lower(node.projectId())))
                .filter(node -> environments.isEmpty() || environments.contains(lower(node.environment())))
                .filter(node -> clusters.isEmpty() || clusters.contains(lower(node.cluster())))
                .filter(node -> !narrowed || nodeKeys.contains(node.cluster() + "|" + node.name()))
                .toList();
    }

    // ------------------------------------------------------------------
    // Aggregation
    // ------------------------------------------------------------------

    private static Map<String, GroupAccumulator> aggregate(List<GkePodUsage> pods, String dimension) {
        Map<String, GroupAccumulator> groups = new LinkedHashMap<>();
        for (GkePodUsage pod : pods) {
            String key;
            GroupAccumulator accumulator;
            switch (dimension) {
                case "environment" -> {
                    key = pod.environment();
                    accumulator = groups.computeIfAbsent(key,
                            ignored -> new GroupAccumulator(key, pod.environment(), pod.environment(),
                                    "", pod.projectId(), pod.projectName(), "", ""));
                }
                case "project" -> {
                    key = pod.projectId();
                    accumulator = groups.computeIfAbsent(key,
                            ignored -> new GroupAccumulator(key, pod.projectName(), pod.environment(),
                                    "", pod.projectId(), pod.projectName(), "", ""));
                }
                case "cluster" -> {
                    key = pod.cluster();
                    accumulator = groups.computeIfAbsent(key,
                            ignored -> new GroupAccumulator(key, pod.cluster(), pod.environment(),
                                    "", pod.projectId(), pod.projectName(), pod.cluster(), ""));
                }
                case "namespace" -> {
                    key = pod.cluster() + "/" + pod.namespace();
                    accumulator = groups.computeIfAbsent(key,
                            ignored -> new GroupAccumulator(key, pod.namespace(), pod.environment(),
                                    pod.usecase(), pod.projectId(), pod.projectName(), pod.cluster(), pod.namespace()));
                }
                default -> {
                    key = pod.usecase();
                    accumulator = groups.computeIfAbsent(key,
                            ignored -> new GroupAccumulator(key, pod.usecase(), pod.environment(),
                                    pod.usecase(), pod.projectId(), pod.projectName(), "", ""));
                }
            }
            accumulator.add(pod);
        }
        return groups;
    }

    private static Summary summarise(GkeSnapshot current,
                                     List<GkePodUsage> pods,
                                     List<GkeNodeUsage> nodes,
                                     Map<String, GroupAccumulator> groups,
                                     long scanIntervalSeconds) {
        double allocCpu = nodes.stream().mapToDouble(GkeNodeUsage::allocatableCpuCores).sum();
        double allocMemory = nodes.stream().mapToDouble(GkeNodeUsage::allocatableMemoryGb).sum();
        double usedCpu = nodes.stream().mapToDouble(GkeNodeUsage::cpuCores).sum();
        double usedMemory = nodes.stream().mapToDouble(GkeNodeUsage::memoryGb).sum();
        double requestCpu = pods.stream().mapToDouble(GkePodUsage::cpuRequestCores).sum();
        double requestMemory = pods.stream().mapToDouble(GkePodUsage::memoryRequestGb).sum();
        double podCpu = pods.stream().mapToDouble(GkePodUsage::cpuCores).sum();
        double podMemory = pods.stream().mapToDouble(GkePodUsage::memoryGb).sum();

        int idlePods = (int) pods.stream().filter(pod -> "IDLE".equals(pod.status())).count();
        int overProvisioned = (int) pods.stream()
                .filter(pod -> pod.finding() != null && pod.finding().contains("Requests are about"))
                .count();
        int idleNodes = (int) nodes.stream().filter(node -> !"healthy".equals(node.idleReason())).count();

        GroupAccumulator top = groups.values().stream()
                .max(Comparator.comparingDouble(GroupAccumulator::wasted))
                .orElse(null);

        Instant capturedAt = current.capturedAt();
        Instant nextScanAt = capturedAt == null ? null : capturedAt.plusSeconds(scanIntervalSeconds);

        return new Summary(
                current.source(),
                capturedAt,
                nextScanAt,
                scanIntervalSeconds,
                current.windowMinutes(),
                pods.size(),
                nodes.size(),
                (int) pods.stream().map(GkePodUsage::cluster).distinct().count(),
                (int) pods.stream().map(GkePodUsage::namespace).distinct().count(),
                idleNodes,
                idlePods,
                overProvisioned,
                round(allocCpu > 0 ? usedCpu / allocCpu * 100 : 0, 1),
                round(allocMemory > 0 ? usedMemory / allocMemory * 100 : 0, 1),
                round(requestCpu > 0 ? podCpu / requestCpu * 100 : 0, 1),
                round(requestMemory > 0 ? podMemory / requestMemory * 100 : 0, 1),
                round(nodes.stream().mapToDouble(GkeNodeUsage::monthlyCost).sum(), 2),
                round(pods.stream().mapToDouble(GkePodUsage::monthlyCost).sum(), 2),
                round(nodes.stream().mapToDouble(GkeNodeUsage::wastedMonthlyCost).sum(), 2),
                top == null ? "" : top.label,
                top == null ? 0 : round(top.wasted(), 2)
        );
    }

    private static final class GroupAccumulator {
        private final String key;
        private final String label;
        private final String environment;
        private final String usecase;
        private final String projectId;
        private final String projectName;
        private final String cluster;
        private final String namespace;
        private final Set<String> nodes = new LinkedHashSet<>();
        private int pods;
        private int idlePods;
        private double cpuCores;
        private double memoryGb;
        private double cpuRequestCores;
        private double memoryRequestGb;
        private double monthlyCost;
        private double wasted;

        private GroupAccumulator(String key, String label, String environment, String usecase,
                                 String projectId, String projectName, String cluster, String namespace) {
            this.key = key;
            this.label = label;
            this.environment = environment;
            this.usecase = usecase;
            this.projectId = projectId;
            this.projectName = projectName;
            this.cluster = cluster;
            this.namespace = namespace;
        }

        private void add(GkePodUsage pod) {
            pods++;
            if ("IDLE".equals(pod.status())) {
                idlePods++;
            }
            nodes.add(pod.cluster() + "|" + pod.node());
            cpuCores += pod.cpuCores();
            memoryGb += pod.memoryGb();
            cpuRequestCores += pod.cpuRequestCores();
            memoryRequestGb += pod.memoryRequestGb();
            monthlyCost += pod.monthlyCost();
            wasted += pod.wastedMonthlyCost();
        }

        private double wasted() {
            return wasted;
        }

        private Group toGroup() {
            return new Group(
                    key,
                    label,
                    environment,
                    usecase,
                    projectId,
                    projectName,
                    cluster,
                    namespace,
                    pods,
                    nodes.size(),
                    idlePods,
                    round(cpuCores, 2),
                    round(memoryGb, 2),
                    round(cpuRequestCores, 2),
                    round(memoryRequestGb, 2),
                    round(cpuRequestCores > 0 ? cpuCores / cpuRequestCores * 100 : 0, 1),
                    round(memoryRequestGb > 0 ? memoryGb / memoryRequestGb * 100 : 0, 1),
                    round(monthlyCost, 2),
                    round(wasted, 2)
            );
        }
    }

    // ------------------------------------------------------------------
    // Sorting and helpers
    // ------------------------------------------------------------------

    private static Comparator<Group> groupComparator(String sort, String direction) {
        Comparator<Group> comparator = switch (sort == null ? "" : sort) {
            case "cost" -> Comparator.comparingDouble(Group::monthlyCost);
            case "cpu" -> Comparator.comparingDouble(Group::cpuUtilPct);
            case "memory" -> Comparator.comparingDouble(Group::memoryUtilPct);
            case "pods" -> Comparator.comparingInt(Group::pods).thenComparingDouble(Group::wastedMonthlyCost);
            default -> Comparator.comparingDouble(Group::wastedMonthlyCost);
        };
        comparator = comparator.thenComparing(Group::label);
        return "asc".equalsIgnoreCase(direction) ? comparator : comparator.reversed();
    }

    private static Comparator<GkePodUsage> podComparator(String sort, String direction) {
        Comparator<GkePodUsage> comparator = switch (sort == null ? "" : sort) {
            case "cost" -> Comparator.comparingDouble(GkePodUsage::monthlyCost);
            case "cpu" -> Comparator.comparingDouble(GkePodUsage::cpuUtilPct);
            case "memory" -> Comparator.comparingDouble(GkePodUsage::memoryUtilPct);
            case "requests" -> Comparator.comparingDouble(GkePodUsage::cpuRequestCores);
            case "name" -> Comparator.comparing(GkePodUsage::name);
            default -> Comparator.comparingDouble(GkePodUsage::wastedMonthlyCost);
        };
        comparator = comparator.thenComparing(GkePodUsage::name);
        boolean ascending = "asc".equalsIgnoreCase(direction) || ("name".equals(sort) && !"desc".equalsIgnoreCase(direction));
        return ascending ? comparator : comparator.reversed();
    }

    private static Comparator<GkeNodeUsage> nodeComparator(String sort, String direction) {
        Comparator<GkeNodeUsage> comparator = switch (sort == null ? "" : sort) {
            case "cost" -> Comparator.comparingDouble(GkeNodeUsage::monthlyCost);
            case "cpu" -> Comparator.comparingDouble(GkeNodeUsage::cpuUtilPct);
            case "memory" -> Comparator.comparingDouble(GkeNodeUsage::memoryUtilPct);
            case "pods" -> Comparator.comparingInt(GkeNodeUsage::pods);
            case "name" -> Comparator.comparing(GkeNodeUsage::name);
            default -> Comparator.comparingDouble(GkeNodeUsage::wastedMonthlyCost);
        };
        comparator = comparator.thenComparing(GkeNodeUsage::name);
        boolean ascending = "asc".equalsIgnoreCase(direction) || ("name".equals(sort) && !"desc".equalsIgnoreCase(direction));
        return ascending ? comparator : comparator.reversed();
    }

    private static String normaliseDimension(String dimension) {
        String value = dimension == null ? "usecase" : dimension.trim().toLowerCase(Locale.ROOT);
        return DIMENSIONS.contains(value) ? value : "usecase";
    }

    private static Set<String> normalise(Collection<String> values) {
        if (values == null) {
            return Set.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank() && !"all".equalsIgnoreCase(value))
                .map(GkeUsageService::lower)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static double round(double value, int places) {
        double factor = Math.pow(10, places);
        return Math.round(value * factor) / factor;
    }
}
