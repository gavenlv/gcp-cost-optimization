package io.finops.service;

import io.finops.domain.Recommendation;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Read model over the recommendation catalogue. Handles filtering, sorting,
 * status transitions and savings summaries; catalogue construction is owned by
 * {@link RecommendationCatalogueFactory}.
 */
@Service
public class RecommendationService {

    private static final Set<String> VALID_STATUSES = Set.of("open", "accepted", "dismissed", "implemented");

    private final RecommendationCatalogueFactory catalogueFactory;
    private final Map<String, String> statuses = new ConcurrentHashMap<>();
    private volatile Map<String, Recommendation> catalogue = Map.of();

    public RecommendationService(RecommendationCatalogueFactory catalogueFactory) {
        this.catalogueFactory = catalogueFactory;
        rebuild();
    }

    /** Rebuilds the backlog from the current resource inventory and spend. */
    public synchronized void rebuild() {
        this.catalogue = catalogueFactory.build();
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    public record Summary(
            double openMonthlySavings,
            double acceptedMonthlySavings,
            double implementedMonthlySavings,
            double annualizedOpenSavings,
            int total,
            int openCount,
            int acceptedCount,
            int dismissedCount,
            int implementedCount,
            List<CategoryBreakdown> byCategory
    ) {
    }

    public record CategoryBreakdown(String category, int count, double monthlySavings) {
    }

    public List<Recommendation> list(String status, String category, String project, String environment,
                                     String service, double minSavings, String sort) {
        List<Recommendation> result = new ArrayList<>();
        for (Recommendation base : catalogue.values()) {
            Recommendation r = withStatus(base);
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase("all")
                    && !r.status().equalsIgnoreCase(status)) {
                continue;
            }
            if (category != null && !category.isBlank() && !r.category().equalsIgnoreCase(category)) {
                continue;
            }
            if (project != null && !project.isBlank() && !r.projectId().equals(project)) {
                continue;
            }
            if (environment != null && !environment.isBlank() && !r.environment().equals(environment)) {
                continue;
            }
            if (service != null && !service.isBlank() && !r.service().equals(service)) {
                continue;
            }
            if (r.monthlySavings() < minSavings) {
                continue;
            }
            result.add(r);
        }
        result.sort(comparator(sort));
        return result;
    }

    private static Comparator<Recommendation> comparator(String sort) {
        return switch (sort == null ? "savings" : sort) {
            case "confidence" -> Comparator.comparingDouble(Recommendation::confidence).reversed()
                    .thenComparing(Comparator.comparingDouble(Recommendation::monthlySavings).reversed());
            case "recent" -> Comparator.comparing(Recommendation::detectedAt).reversed()
                    .thenComparing(Comparator.comparingDouble(Recommendation::monthlySavings).reversed());
            case "effort" -> Comparator.comparing(Recommendation::effort)
                    .thenComparing(Comparator.comparingDouble(Recommendation::monthlySavings).reversed());
            default -> Comparator.comparingDouble(Recommendation::monthlySavings).reversed();
        };
    }

    public List<Recommendation> top(Set<String> projects, Set<String> environments, int limit) {
        return list("open", null, null, null, null, 0, "savings").stream()
                .filter(r -> projects.isEmpty() || projects.contains(r.projectId()))
                .filter(r -> environments.isEmpty() || environments.contains(r.environment()))
                .limit(limit)
                .toList();
    }

    public double openSavings(Set<String> projects, Set<String> environments) {
        return catalogue.values().stream()
                .map(this::withStatus)
                .filter(r -> r.status().equals("open"))
                .filter(r -> projects.isEmpty() || projects.contains(r.projectId()))
                .filter(r -> environments.isEmpty() || environments.contains(r.environment()))
                .mapToDouble(Recommendation::monthlySavings)
                .sum();
    }

    public int openCount(Set<String> projects, Set<String> environments) {
        return (int) catalogue.values().stream()
                .map(this::withStatus)
                .filter(r -> r.status().equals("open"))
                .filter(r -> projects.isEmpty() || projects.contains(r.projectId()))
                .filter(r -> environments.isEmpty() || environments.contains(r.environment()))
                .count();
    }

    public Summary summary() {
        List<Recommendation> all = catalogue.values().stream().map(this::withStatus).toList();
        double open = sum(all, "open");
        double accepted = sum(all, "accepted");
        double implemented = sum(all, "implemented");

        Map<String, double[]> byCategory = new LinkedHashMap<>();
        for (Recommendation r : all) {
            double[] values = byCategory.computeIfAbsent(r.category(), k -> new double[2]);
            values[0] += 1;
            if (r.status().equals("open")) {
                values[1] += r.monthlySavings();
            }
        }
        List<CategoryBreakdown> categories = byCategory.entrySet().stream()
                .map(e -> new CategoryBreakdown(e.getKey(), (int) e.getValue()[0], round(e.getValue()[1])))
                .sorted(Comparator.comparingDouble(CategoryBreakdown::monthlySavings).reversed())
                .toList();

        return new Summary(
                round(open),
                round(accepted),
                round(implemented),
                round(open * 12),
                all.size(),
                countStatus(all, "open"),
                countStatus(all, "accepted"),
                countStatus(all, "dismissed"),
                countStatus(all, "implemented"),
                categories
        );
    }

    public Optional<Recommendation> updateStatus(String id, String status) {
        if (status == null || !VALID_STATUSES.contains(status.toLowerCase())) {
            throw new IllegalArgumentException("Unsupported status: " + status);
        }
        Recommendation base = catalogue.get(id);
        if (base == null) {
            return Optional.empty();
        }
        statuses.put(id, status.toLowerCase());
        return Optional.of(withStatus(base));
    }

    public List<Recommendation> all() {
        return catalogue.values().stream().map(this::withStatus).toList();
    }

    // ------------------------------------------------------------------
    // Internal
    // ------------------------------------------------------------------

    private Recommendation withStatus(Recommendation base) {
        String status = statuses.getOrDefault(base.id(), "open");
        if (status.equals(base.status())) {
            return base;
        }
        return new Recommendation(
                base.id(), base.ruleId(), base.title(), base.description(), base.category(),
                base.service(), base.projectId(), base.projectName(), base.environment(), base.region(),
                base.resourceName(), base.monthlyCost(), base.monthlySavings(), base.effort(), base.risk(),
                base.confidence(), status, base.action(), base.evidence(), base.detectedAt()
        );
    }

    private static double sum(List<Recommendation> list, String status) {
        return list.stream().filter(r -> r.status().equals(status)).mapToDouble(Recommendation::monthlySavings).sum();
    }

    private static int countStatus(List<Recommendation> list, String status) {
        return (int) list.stream().filter(r -> r.status().equals(status)).count();
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
