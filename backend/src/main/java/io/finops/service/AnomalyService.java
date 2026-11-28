package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Anomaly;
import io.finops.domain.CostRecord;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Detects daily cost deviations per project + service using a trailing median
 * baseline, and classifies the most likely cause for the investigation feed.
 */
@Service
public class AnomalyService {

    private static final int WINDOW_DAYS = 120;
    private static final int BASELINE_DAYS = 28;

    private final Dataset dataset;
    private volatile List<Anomaly> anomalies = List.of();

    public AnomalyService(Dataset dataset) {
        this.dataset = dataset;
        rebuild();
    }

    /** Re-runs detection over the current billing snapshot. */
    public synchronized void rebuild() {
        LocalDate windowStart = dataset.maxDate().minusDays(WINDOW_DAYS);
        Map<String, TreeMap<LocalDate, Double>> series = new HashMap<>();
        List<Anomaly> detected = new ArrayList<>();

        for (CostRecord r : dataset.records()) {
            if (r.date().isBefore(windowStart.minusDays(BASELINE_DAYS))) {
                continue;
            }
            String key = r.projectId() + "|" + r.service();
            series.computeIfAbsent(key, k -> new TreeMap<>()).merge(r.date(), r.cost(), Double::sum);
        }

        for (Map.Entry<String, TreeMap<LocalDate, Double>> entry : series.entrySet()) {
            String[] split = entry.getKey().split("\\|", 2);
            String projectId = split[0];
            String service = split[1];
            Dataset.ProjectInfo project = dataset.projects().get(projectId);
            TreeMap<LocalDate, Double> daily = entry.getValue();

            for (Map.Entry<LocalDate, Double> point : daily.entrySet()) {
                LocalDate date = point.getKey();
                if (date.isBefore(windowStart)) {
                    continue;
                }
                List<Double> baseline = new ArrayList<>();
                for (int i = 1; i <= BASELINE_DAYS; i++) {
                    Double value = daily.get(date.minusDays(i));
                    if (value != null) {
                        baseline.add(value);
                    }
                }
                if (baseline.size() < 14) {
                    continue;
                }
                double expected = median(baseline);
                double actual = point.getValue();
                double delta = actual - expected;
                if (delta < 120 || actual < expected * 1.5) {
                    continue;
                }
                double deltaPct = expected <= 0 ? 0 : delta / expected * 100;
                String severity = delta >= 1500 ? "high" : delta >= 600 ? "medium" : "low";
                detected.add(new Anomaly(
                        slug(projectId + "-" + service + "-" + date),
                        date,
                        projectId,
                        project != null ? project.name() : projectId,
                        project != null ? project.environment() : "production",
                        service,
                        round(expected),
                        round(actual),
                        round(delta),
                        round(deltaPct),
                        severity,
                        cause(service)
                ));
            }
        }
        detected.sort(Comparator.comparing(Anomaly::date).reversed().thenComparing(Comparator.comparingDouble(Anomaly::delta).reversed()));
        if (detected.size() > 80) {
            detected.subList(80, detected.size()).clear();
        }
        this.anomalies = List.copyOf(detected);
    }

    public List<Anomaly> list(LocalDate from, LocalDate to, Set<String> projects, Set<String> environments, String severity) {
        return anomalies.stream()
                .filter(a -> !a.date().isBefore(from) && !a.date().isAfter(to))
                .filter(a -> projects.isEmpty() || projects.contains(a.projectId()))
                .filter(a -> environments.isEmpty() || environments.contains(a.environment()))
                .filter(a -> severity == null || severity.isBlank() || severity.equalsIgnoreCase(a.severity()))
                .toList();
    }

    public int count(LocalDate from, LocalDate to, Set<String> projects, Set<String> environments) {
        return list(from, to, projects, environments, null).size();
    }

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compare);
        int size = sorted.size();
        return size % 2 == 1 ? sorted.get(size / 2) : (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
    }

    private static String cause(String service) {
        return switch (service) {
            case "Networking", "Cloud CDN" -> "Unexpected egress volume — campaign traffic or backup replication";
            case "BigQuery" -> "Query volume spike — likely missing partition filter or ad-hoc load";
            case "Cloud Storage" -> "Storage operations or egress spike — lifecycle or crawler job";
            case "Compute Engine" -> "Autoscaler overshoot or orphaned workload";
            case "Vertex AI" -> "Batch prediction or training job outside the scheduled window";
            case "Cloud Logging", "Cloud Monitoring" -> "Log verbosity change or debug deployment";
            case "Cloud Dataflow" -> "Pipeline backlog triggered worker scale-out";
            default -> "Traffic-driven spend increase";
        };
    }

    private static String slug(String value) {
        return value.toLowerCase().replaceAll("[^a-z0-9]+", "-");
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
