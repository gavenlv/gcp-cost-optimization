package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.ResourceDetail;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Drill-down queries over the resource inventory. The footprint totals are only
 * the first level; this service exposes the individual resources so the UI can
 * filter by project, wildcard name, label and cost, and sort by size or run-rate.
 */
@Service
public class ResourceDetailService {

    private final Dataset dataset;

    public ResourceDetailService(Dataset dataset) {
        this.dataset = dataset;
    }

    public record Summary(int resources, double sizeGb, double monthlyCost, double vCpu) {
    }

    public record Result(
            String service,
            Summary summary,
            Map<String, List<String>> labels,
            List<ResourceDetail> items
    ) {
    }

    public Result details(Collection<String> projects, Collection<String> environments, String service,
                          String name, Collection<String> labelFilters, Double minCost, Double maxCost,
                          String sort, String direction) {
        Set<String> projectFilter = normalise(projects);
        Set<String> environmentFilter = normalise(environments);
        String serviceFilter = service == null || service.isBlank() || "all".equalsIgnoreCase(service)
                ? null
                : service.trim().toLowerCase(Locale.ROOT);

        List<ResourceDetail> base = dataset.inventoryDetails().stream()
                .filter(detail -> matches(projectFilter, detail.projectId()))
                .filter(detail -> matches(environmentFilter, detail.environment()))
                .filter(detail -> serviceFilter == null || serviceFilter.equals(detail.service().toLowerCase(Locale.ROOT)))
                .toList();

        Pattern pattern = namePattern(name);
        List<String> labels = labelFilters == null ? List.of() : labelFilters.stream()
                .filter(value -> value != null && !value.isBlank())
                .toList();

        List<ResourceDetail> items = base.stream()
                .filter(detail -> pattern == null || pattern.matcher(detail.name()).find())
                .filter(detail -> labelMatches(detail, labels))
                .filter(detail -> minCost == null || detail.monthlyCost() >= minCost)
                .filter(detail -> maxCost == null || detail.monthlyCost() <= maxCost)
                .sorted(comparator(sort, direction))
                .toList();

        double sizeGb = items.stream()
                .map(ResourceDetail::sizeGb)
                .filter(value -> value != null)
                .mapToDouble(Double::doubleValue)
                .sum();
        double monthlyCost = items.stream().mapToDouble(ResourceDetail::monthlyCost).sum();
        double vCpu = items.stream()
                .map(ResourceDetail::vCpu)
                .filter(value -> value != null)
                .mapToDouble(Double::doubleValue)
                .sum();

        Summary summary = new Summary(items.size(), round(sizeGb), round(monthlyCost), round(vCpu));
        return new Result(service == null || service.isBlank() ? "All services" : service,
                summary, labelFacets(base), items);
    }

    private static Comparator<ResourceDetail> comparator(String sort, String direction) {
        Comparator<ResourceDetail> comparator = switch (sort == null ? "size" : sort.toLowerCase(Locale.ROOT)) {
            case "cost" -> Comparator.comparingDouble(ResourceDetail::monthlyCost);
            case "name" -> Comparator.comparing(ResourceDetail::name, String.CASE_INSENSITIVE_ORDER);
            case "project" -> Comparator.comparing(ResourceDetail::projectName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(ResourceDetail::name, String.CASE_INSENSITIVE_ORDER);
            case "service" -> Comparator.comparing(ResourceDetail::service)
                    .thenComparing(ResourceDetail::name, String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparingDouble(
                    detail -> detail.sizeGb() == null ? 0 : detail.sizeGb());
        };
        if (!"asc".equalsIgnoreCase(direction)) {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(ResourceDetail::name, String.CASE_INSENSITIVE_ORDER);
    }

    private static Map<String, List<String>> labelFacets(List<ResourceDetail> details) {
        Map<String, Set<String>> facets = new TreeMap<>();
        for (ResourceDetail detail : details) {
            detail.labels().forEach((key, value) ->
                    facets.computeIfAbsent(key, ignored -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)).add(value));
        }
        Map<String, List<String>> result = new LinkedHashMap<>();
        facets.forEach((key, values) -> result.put(key, List.copyOf(values)));
        return result;
    }

    private static boolean labelMatches(ResourceDetail detail, List<String> filters) {
        for (String filter : filters) {
            String[] parts = filter.split("=", 2);
            String key = parts[0].trim().toLowerCase(Locale.ROOT);
            String expected = parts.length == 2 ? parts[1].trim().toLowerCase(Locale.ROOT) : null;
            String actual = detail.labels().entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(key))
                    .map(entry -> entry.getValue().toLowerCase(Locale.ROOT))
                    .findFirst()
                    .orElse(null);
            if (actual == null || (expected != null && !expected.isEmpty() && !actual.equals(expected))) {
                return false;
            }
        }
        return true;
    }

    private static Pattern namePattern(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String value = name.trim();
        if (!value.contains("*") && !value.contains("?")) {
            return Pattern.compile("(?i).*" + Pattern.quote(value) + ".*");
        }
        StringBuilder regex = new StringBuilder("(?i)^");
        for (char character : value.toCharArray()) {
            switch (character) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                default -> regex.append(Pattern.quote(String.valueOf(character)));
            }
        }
        return Pattern.compile(regex.append('$').toString());
    }

    private static Set<String> normalise(Collection<String> values) {
        if (values == null) {
            return Set.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank() && !"all".equalsIgnoreCase(value))
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean matches(Set<String> filter, String value) {
        return filter.isEmpty() || (value != null && filter.contains(value.toLowerCase(Locale.ROOT)));
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
