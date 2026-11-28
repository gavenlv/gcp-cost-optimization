package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Anomaly;
import io.finops.domain.CostFilter;
import io.finops.domain.CostRecord;
import io.finops.domain.Recommendation;
import io.finops.util.Periods;
import io.finops.util.Periods.Granularity;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Core aggregation engine: KPIs, trend series, drilldown tables and raw line items.
 */
@Service
public class AnalyticsService {

    private static final Set<String> ELIGIBLE_FOR_COMMITMENT =
            Set.of("Compute Engine", "Kubernetes Engine", "Cloud SQL");
    private static final Set<String> COMMITTED_MODELS =
            Set.of("commit-1y", "commit-3y", "sustained");
    private static final Set<String> IDLE_RULES =
            Set.of("idle-vm", "scheduling", "unattached-disk", "unused-lb", "unused-ip");

    private final Dataset dataset;
    private final BudgetService budgetService;
    private final RecommendationService recommendationService;
    private final AnomalyService anomalyService;
    private final FilterOptionsProvider filterOptionsProvider;
    private volatile FilterOptions filterOptions;

    public AnalyticsService(Dataset dataset, BudgetService budgetService,
                            RecommendationService recommendationService, AnomalyService anomalyService,
                            FilterOptionsProvider filterOptionsProvider) {
        this.dataset = dataset;
        this.budgetService = budgetService;
        this.recommendationService = recommendationService;
        this.anomalyService = anomalyService;
        this.filterOptionsProvider = filterOptionsProvider;
        refresh();
    }

    /** Recomputes filter options after the billing snapshot changes. */
    public synchronized void refresh() {
        this.filterOptions = filterOptionsProvider.build();
    }

    // ------------------------------------------------------------------
    // Reference data
    // ------------------------------------------------------------------

    public record FilterOptions(
            String currency,
            LocalDate minDate,
            LocalDate maxDate,
            long lineItems,
            List<Dataset.ProjectInfo> projects,
            List<String> environments,
            List<String> usecases,
            List<String> services,
            List<String> skus,
            List<String> regions,
            List<String> zones,
            List<String> pricingModels,
            List<DeploymentRegion> deploymentRegions,
            List<String> availableMonths
    ) {
    }

    public record DeploymentRegion(String id, String name, String role) {
    }

    public FilterOptions options() {
        return filterOptions;
    }

    // ------------------------------------------------------------------
    // Overview
    // ------------------------------------------------------------------

    public record Slice(String key, String label, double cost, double share, double changePct) {
    }

    public record TrendPoint(LocalDate date, double cost, Double budget) {
    }

    public record MonthlyPoint(String period, double cost) {
    }

    public record Kpi(
            double totalCost,
            double previousCost,
            double changePct,
            double avgDaily,
            double monthToDate,
            double projectedMonthEnd,
            double scopedMonthlyBudget,
            double budgetUtilizationPct,
            double savingsPotential,
            int openRecommendations,
            int idleResources,
            double committedCoveragePct,
            int anomalyCount,
            int days
    ) {
    }

    public record Overview(
            LocalDate from,
            LocalDate to,
            Kpi kpis,
            List<TrendPoint> trend,
            List<Slice> byService,
            List<Slice> byEnvironment,
            List<Slice> byProject,
            List<Slice> byRegion,
            List<Slice> byPricingModel,
            List<Slice> byUsecase,
            List<MonthlyPoint> monthlyTrend,
            List<Anomaly> anomalies,
            List<Recommendation> recommendations
    ) {
    }

    public Overview overview(CostFilter filter) {
        LocalDate from = filter.from();
        LocalDate to = filter.to();
        List<CostRecord> current = filtered(filter);

        long durationDays = ChronoUnit.DAYS.between(from, to) + 1;
        LocalDate previousTo = from.minusDays(1);
        LocalDate previousFrom = previousTo.minusDays(durationDays - 1);
        List<CostRecord> previous = filtered(filter.withRange(previousFrom, previousTo));

        double total = sum(current);
        double previousTotal = sum(previous);

        Map<LocalDate, Double> daily = new TreeMap<>();
        for (CostRecord r : current) {
            daily.merge(r.date(), r.cost(), Double::sum);
        }

        YearMonth month = YearMonth.from(to);
        LocalDate monthStart = month.atDay(1);
        double monthToDate = sum(filtered(filter.withRange(monthStart, to)));
        boolean currentMonth = month.equals(YearMonth.from(dataset.maxDate()));
        double projected = currentMonth
                ? monthToDate / Math.max(1, to.getDayOfMonth()) * month.lengthOfMonth()
                : monthToDate;

        Set<String> budgetProjects = filter.projects().isEmpty()
                ? dataset.projects().keySet()
                : filter.projects();
        double scopedBudget = budgetProjects.stream().mapToDouble(budgetService::monthlyBudget).sum();

        List<TrendPoint> trend = new ArrayList<>();
        double dailyBudget = scopedBudget > 0 ? scopedBudget / month.lengthOfMonth() : 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            Double budgetLine = currentMonth && YearMonth.from(date).equals(month) ? round(dailyBudget) : null;
            trend.add(new TrendPoint(date, round(daily.getOrDefault(date, 0.0)), budgetLine));
        }

        double committedCost = 0;
        double eligibleCost = 0;
        for (CostRecord r : current) {
            if (ELIGIBLE_FOR_COMMITMENT.contains(r.service())) {
                eligibleCost += r.cost();
                if (COMMITTED_MODELS.contains(r.pricingModel())) {
                    committedCost += r.cost();
                }
            }
        }

        List<Anomaly> anomalies = anomalyService.list(from, to, filter.projects(), filter.environments(), null)
                .stream().limit(6).toList();

        int idleResources = (int) dataset.resources().stream()
                .filter(r -> r.potentialSavings() >= 1)
                .filter(r -> IDLE_RULES.contains(r.ruleId()))
                .filter(r -> filter.projects().isEmpty() || filter.projects().contains(r.projectId()))
                .filter(r -> filter.environments().isEmpty() || filter.environments().contains(r.environment()))
                .count();

        Kpi kpis = new Kpi(
                round(total),
                round(previousTotal),
                percent(total - previousTotal, previousTotal),
                round(total / Math.max(1, durationDays)),
                round(monthToDate),
                round(projected),
                round(scopedBudget),
                scopedBudget > 0 ? round(projected / scopedBudget * 100) : 0,
                round(recommendationService.openSavings(filter.projects(), filter.environments())),
                recommendationService.openCount(filter.projects(), filter.environments()),
                idleResources,
                eligibleCost > 0 ? round(committedCost / eligibleCost * 100) : 0,
                anomalies.size(),
                (int) durationDays
        );

        return new Overview(
                from,
                to,
                kpis,
                trend,
                slices(current, previous, CostRecord::service, CostRecord::service, 10),
                slices(current, previous, CostRecord::environment, r -> humanize(r.environment()), 6),
                slices(current, previous, CostRecord::projectId, CostRecord::projectName, 8),
                slices(current, previous, CostRecord::region, r -> regionLabel(r.region()), 6),
                slices(current, previous, CostRecord::pricingModel, r -> modelLabel(r.pricingModel()), 6),
                slices(current, previous, CostRecord::usecase, r -> humanize(r.usecase()), 8),
                monthlyTrend(filter),
                anomalies,
                recommendationService.top(filter.projects(), filter.environments(), 6)
        );
    }

    private List<MonthlyPoint> monthlyTrend(CostFilter filter) {
        LocalDate end = dataset.maxDate();
        LocalDate start = end.withDayOfMonth(1).minusMonths(11);
        Map<String, Double> totals = new TreeMap<>();
        for (CostRecord r : filtered(filter.withRange(start, end))) {
            totals.merge(Periods.bucket(r.date(), Granularity.MONTH), r.cost(), Double::sum);
        }
        List<MonthlyPoint> result = new ArrayList<>();
        YearMonth cursor = YearMonth.from(start);
        YearMonth last = YearMonth.from(end);
        while (!cursor.isAfter(last)) {
            String key = cursor.toString();
            result.add(new MonthlyPoint(key, round(totals.getOrDefault(key, 0.0))));
            cursor = cursor.plusMonths(1);
        }
        return result;
    }

    private List<Slice> slices(List<CostRecord> current, List<CostRecord> previous,
                               Function<CostRecord, String> keyFn, Function<CostRecord, String> labelFn,
                               int limit) {
        Map<String, Double> currentTotals = new LinkedHashMap<>();
        Map<String, Double> previousTotals = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (CostRecord r : current) {
            String key = keyFn.apply(r);
            currentTotals.merge(key, r.cost(), Double::sum);
            labels.putIfAbsent(key, labelFn.apply(r));
        }
        for (CostRecord r : previous) {
            previousTotals.merge(keyFn.apply(r), r.cost(), Double::sum);
        }
        double total = currentTotals.values().stream().mapToDouble(Double::doubleValue).sum();
        return currentTotals.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(limit)
                .map(e -> new Slice(
                        e.getKey(),
                        labels.getOrDefault(e.getKey(), e.getKey()),
                        round(e.getValue()),
                        total > 0 ? round(e.getValue() / total * 100) : 0,
                        percent(e.getValue() - previousTotals.getOrDefault(e.getKey(), 0.0),
                                previousTotals.getOrDefault(e.getKey(), 0.0))
                ))
                .toList();
    }

    // ------------------------------------------------------------------
    // Series
    // ------------------------------------------------------------------

    public record Point(String period, double cost) {
    }

    public record SeriesGroup(String key, String label, Map<String, String> parts, double total, double share,
                              double changePct, List<Point> points) {
    }

    public record SeriesResult(String granularity, List<String> periods, List<SeriesGroup> groups,
                               double grandTotal, long lineCount) {
    }

    public SeriesResult series(CostFilter filter, List<String> dimensions, String granularityValue, int top) {
        Granularity granularity = Periods.parse(granularityValue);
        List<String> dims = dimensions.stream().filter(AnalyticsService::isDimension).toList();
        List<CostRecord> current = filtered(filter);

        long durationDays = ChronoUnit.DAYS.between(filter.from(), filter.to()) + 1;
        LocalDate previousTo = filter.from().minusDays(1);
        LocalDate previousFrom = previousTo.minusDays(durationDays - 1);
        List<CostRecord> previous = filtered(filter.withRange(previousFrom, previousTo));

        List<String> periods = periods(filter.from(), filter.to(), granularity);
        Map<String, Integer> periodIndex = new LinkedHashMap<>();
        for (int i = 0; i < periods.size(); i++) {
            periodIndex.put(periods.get(i), i);
        }

        Map<String, GroupAcc> groups = new LinkedHashMap<>();
        for (CostRecord r : current) {
            String key = dims.isEmpty() ? "All spend" : compositeKey(r, dims);
            GroupAcc acc = groups.computeIfAbsent(key, k -> new GroupAcc(k, labelFor(r, dims), partsFor(r, dims), periods.size()));
            Integer index = periodIndex.get(Periods.bucket(r.date(), granularity));
            if (index != null) {
                acc.values[index] += r.cost();
            }
            acc.total += r.cost();
        }
        for (CostRecord r : previous) {
            String key = dims.isEmpty() ? "All spend" : compositeKey(r, dims);
            GroupAcc acc = groups.get(key);
            if (acc != null) {
                acc.previous += r.cost();
            }
        }

        double grandTotal = groups.values().stream().mapToDouble(g -> g.total).sum();
        List<GroupAcc> sorted = groups.values().stream()
                .sorted(Comparator.comparingDouble((GroupAcc g) -> g.total).reversed())
                .toList();

        List<SeriesGroup> result = new ArrayList<>();
        int limit = top <= 0 ? sorted.size() : top;
        List<GroupAcc> kept = new ArrayList<>();
        GroupAcc other = null;
        for (int i = 0; i < sorted.size(); i++) {
            GroupAcc acc = sorted.get(i);
            if (i < limit) {
                kept.add(acc);
            } else {
                if (other == null) {
                    other = new GroupAcc("Other", "Other (" + (sorted.size() - limit) + " groups)", Map.of(), periods.size());
                }
                other.total += acc.total;
                other.previous += acc.previous;
                for (int p = 0; p < acc.values.length; p++) {
                    other.values[p] += acc.values[p];
                }
            }
        }
        if (other != null) {
            kept.add(other);
        }
        for (GroupAcc acc : kept) {
            List<Point> points = new ArrayList<>();
            for (int i = 0; i < periods.size(); i++) {
                points.add(new Point(periods.get(i), round(acc.values[i])));
            }
            result.add(new SeriesGroup(
                    acc.key,
                    acc.label,
                    acc.parts,
                    round(acc.total),
                    grandTotal > 0 ? round(acc.total / grandTotal * 100) : 0,
                    percent(acc.total - acc.previous, acc.previous),
                    points
            ));
        }

        return new SeriesResult(granularity.name().toLowerCase(), periods, result, round(grandTotal), current.size());
    }

    private static final class GroupAcc {
        final String key;
        final String label;
        final Map<String, String> parts;
        final double[] values;
        double total;
        double previous;

        GroupAcc(String key, String label, Map<String, String> parts, int periods) {
            this.key = key;
            this.label = label;
            this.parts = parts;
            this.values = new double[periods];
        }
    }

    private static List<String> periods(LocalDate from, LocalDate to, Granularity granularity) {
        LinkedHashSet<String> buckets = new LinkedHashSet<>();
        switch (granularity) {
            case DAY -> {
                for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                    buckets.add(Periods.bucket(d, granularity));
                }
            }
            case WEEK -> {
                for (LocalDate d = Periods.weekStart(from); !d.isAfter(to); d = d.plusWeeks(1)) {
                    buckets.add(Periods.bucket(d, granularity));
                }
            }
            case MONTH -> {
                YearMonth cursor = YearMonth.from(from);
                YearMonth last = YearMonth.from(to);
                while (!cursor.isAfter(last)) {
                    buckets.add(cursor.toString());
                    cursor = cursor.plusMonths(1);
                }
            }
        }
        return List.copyOf(buckets);
    }

    private static String compositeKey(CostRecord r, List<String> dims) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dims.size(); i++) {
            if (i > 0) {
                sb.append(" · ");
            }
            sb.append(dimValue(r, dims.get(i)));
        }
        return sb.toString();
    }

    private static String labelFor(CostRecord r, List<String> dims) {
        if (dims.size() == 1) {
            return switch (dims.getFirst()) {
                case "project" -> r.projectName();
                case "environment" -> humanize(r.environment());
                case "usecase" -> humanize(r.usecase());
                case "region" -> regionLabel(r.region());
                case "pricingModel" -> modelLabel(r.pricingModel());
                case "zone" -> r.zone().isBlank() ? r.region() : r.zone();
                default -> dimValue(r, dims.getFirst());
            };
        }
        return compositeKey(r, dims);
    }

    private static Map<String, String> partsFor(CostRecord r, List<String> dims) {
        Map<String, String> parts = new LinkedHashMap<>();
        for (String dim : dims) {
            parts.put(dim, dimValue(r, dim));
        }
        return parts;
    }

    private static boolean isDimension(String dim) {
        return Set.of("project", "environment", "usecase", "service", "sku", "region", "zone", "pricingModel").contains(dim);
    }

    private static String dimValue(CostRecord r, String dim) {
        return switch (dim) {
            case "project" -> r.projectId();
            case "environment" -> r.environment();
            case "usecase" -> r.usecase();
            case "service" -> r.service();
            case "sku" -> r.sku();
            case "region" -> r.region();
            case "zone" -> r.zone().isBlank() ? "regional" : r.zone();
            case "pricingModel" -> r.pricingModel();
            default -> "All spend";
        };
    }

    // ------------------------------------------------------------------
    // Drilldown table
    // ------------------------------------------------------------------

    public record TableRow(String key, String label, double cost, double share, double previousCost,
                           double changePct, double avgDaily, int lineItems, List<Double> spark) {
    }

    public List<TableRow> table(CostFilter filter, String dimension, int limit) {
        String dim = isDimension(dimension) ? dimension : "service";
        List<CostRecord> current = filtered(filter);
        long durationDays = Math.max(1, ChronoUnit.DAYS.between(filter.from(), filter.to()) + 1);

        LocalDate previousTo = filter.from().minusDays(1);
        LocalDate previousFrom = previousTo.minusDays(durationDays - 1);
        List<CostRecord> previous = filtered(filter.withRange(previousFrom, previousTo));

        Map<String, Double> totals = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Map<String, Double>> weekly = new LinkedHashMap<>();
        for (CostRecord r : current) {
            String key = dimValue(r, dim);
            totals.merge(key, r.cost(), Double::sum);
            labels.putIfAbsent(key, labelFor(r, List.of(dim)));
            counts.merge(key, 1, Integer::sum);
            weekly.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .merge(Periods.bucket(r.date(), Granularity.WEEK), r.cost(), Double::sum);
        }
        Map<String, Double> previousTotals = new LinkedHashMap<>();
        for (CostRecord r : previous) {
            previousTotals.merge(dimValue(r, dim), r.cost(), Double::sum);
        }

        List<String> weeks = periods(
                Periods.weekStart(filter.from()).isBefore(filter.to().minusWeeks(7))
                        ? filter.to().minusWeeks(7) : filter.from(),
                filter.to(), Granularity.WEEK);
        List<String> sparkWeeks = weeks.size() > 8 ? weeks.subList(weeks.size() - 8, weeks.size()) : weeks;

        double total = totals.values().stream().mapToDouble(Double::doubleValue).sum();
        return totals.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(limit <= 0 ? Long.MAX_VALUE : limit)
                .map(e -> {
                    Map<String, Double> keyWeeks = weekly.getOrDefault(e.getKey(), Map.of());
                    List<Double> spark = sparkWeeks.stream()
                            .map(w -> round(keyWeeks.getOrDefault(w, 0.0)))
                            .toList();
                    double previousValue = previousTotals.getOrDefault(e.getKey(), 0.0);
                    return new TableRow(
                            e.getKey(),
                            labels.getOrDefault(e.getKey(), e.getKey()),
                            round(e.getValue()),
                            total > 0 ? round(e.getValue() / total * 100) : 0,
                            round(previousValue),
                            percent(e.getValue() - previousValue, previousValue),
                            round(e.getValue() / durationDays),
                            counts.getOrDefault(e.getKey(), 0),
                            spark
                    );
                })
                .toList();
    }

    // ------------------------------------------------------------------
    // Raw records
    // ------------------------------------------------------------------

    public record RecordsPage(List<CostRecord> items, long total, int page, int size, double totalCost, String sort) {
    }

    public RecordsPage records(CostFilter filter, int page, int size, String sort) {
        List<CostRecord> rows = new ArrayList<>(filtered(filter));
        double totalCost = rows.stream().mapToDouble(CostRecord::cost).sum();
        Comparator<CostRecord> comparator = switch (sort == null ? "cost-desc" : sort) {
            case "cost-asc" -> Comparator.comparingDouble(CostRecord::cost);
            case "date-desc" -> Comparator.comparing(CostRecord::date).reversed()
                    .thenComparing(Comparator.comparingDouble(CostRecord::cost).reversed());
            case "date-asc" -> Comparator.comparing(CostRecord::date)
                    .thenComparing(Comparator.comparingDouble(CostRecord::cost).reversed());
            case "usage-desc" -> Comparator.comparingDouble(CostRecord::usage).reversed();
            default -> Comparator.comparingDouble(CostRecord::cost).reversed();
        };
        rows.sort(comparator);
        int safeSize = Math.min(Math.max(size, 1), 200);
        int safePage = Math.max(page, 0);
        int fromIndex = Math.min(safePage * safeSize, rows.size());
        int toIndex = Math.min(fromIndex + safeSize, rows.size());
        return new RecordsPage(rows.subList(fromIndex, toIndex), rows.size(), safePage, safeSize,
                round(totalCost), sort == null ? "cost-desc" : sort);
    }

    public List<CostRecord> filtered(CostFilter filter) {
        return dataset.records().stream().filter(filter::matches).toList();
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    public static String humanize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String[] words = value.replace('_', '-').split("-");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    private static String regionLabel(String region) {
        return switch (region) {
            case "eu-west2" -> "eu-west2 · London";
            case "eu-west1" -> "eu-west1 · Belgium";
            case "EU" -> "EU multi-region";
            case "global" -> "Global";
            default -> region;
        };
    }

    private static String modelLabel(String model) {
        return switch (model) {
            case "on-demand" -> "On-demand";
            case "commit-1y" -> "Committed · 1 year";
            case "commit-3y" -> "Committed · 3 years";
            case "spot" -> "Spot";
            case "sustained" -> "Sustained use";
            case "autopilot" -> "GKE Autopilot";
            case "edition" -> "BigQuery editions";
            default -> humanize(model);
        };
    }

    private static double sum(List<CostRecord> records) {
        return records.stream().mapToDouble(CostRecord::cost).sum();
    }

    private static double percent(double delta, double base) {
        if (base <= 0) {
            return delta > 0 ? 100 : 0;
        }
        return round(delta / base * 100);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
