package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Budget;
import io.finops.domain.CostRecord;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Budget envelopes derived from trailing run-rate and compared against actuals.
 */
@Service
public class BudgetService {

    private final Dataset dataset;
    private volatile Map<YearMonth, Map<String, Double>> actuals = Map.of();
    private volatile Map<String, Double> monthlyBudgets = Map.of();

    public BudgetService(Dataset dataset) {
        this.dataset = dataset;
        rebuild();
    }

    /** Recomputes envelopes from the current billing snapshot. */
    public synchronized void rebuild() {
        Map<YearMonth, Map<String, Double>> byMonth = new HashMap<>();
        for (CostRecord r : dataset.records()) {
            byMonth.computeIfAbsent(YearMonth.from(r.date()), m -> new HashMap<>())
                    .merge(r.projectId(), r.cost(), Double::sum);
        }
        Map<YearMonth, Map<String, Double>> indexed = new LinkedHashMap<>();
        byMonth.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> indexed.put(e.getKey(), Map.copyOf(e.getValue())));

        List<YearMonth> months = new ArrayList<>(indexed.keySet());
        Map<String, Double> budgets = new LinkedHashMap<>();
        for (String projectId : dataset.projects().keySet()) {
            double sum = 0;
            int count = 0;
            for (int i = Math.max(0, months.size() - 4); i < months.size() - 1; i++) {
                sum += indexed.get(months.get(i)).getOrDefault(projectId, 0.0);
                count++;
            }
            double average = count == 0 ? 0 : sum / count;
            budgets.put(projectId, Math.round(average * 1.04 / 100.0) * 100.0);
        }

        this.actuals = java.util.Collections.unmodifiableMap(indexed);
        this.monthlyBudgets = java.util.Collections.unmodifiableMap(budgets);
    }

    public YearMonth currentMonth() {
        return YearMonth.from(dataset.maxDate());
    }

    public double monthlyBudget(String projectId) {
        return monthlyBudgets.getOrDefault(projectId, 0.0);
    }

    public double totalBudget(YearMonth month) {
        return monthlyBudgets.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    public double totalBudgetForCurrentMonth() {
        return totalBudget(currentMonth());
    }

    public List<Budget> forMonth(YearMonth month) {
        boolean current = month.equals(currentMonth());
        Map<String, Double> actualMap = actuals.getOrDefault(month, Map.of());
        List<Budget> budgets = new ArrayList<>();
        for (Dataset.ProjectInfo project : dataset.projects().values()) {
            double budget = monthlyBudget(project.id());
            double actual = actualMap.getOrDefault(project.id(), 0.0);
            int elapsed = current ? dataset.maxDate().getDayOfMonth() : month.lengthOfMonth();
            double forecast = current ? actual / Math.max(1, elapsed) * month.lengthOfMonth() : actual;
            double utilization = budget <= 0 ? 0 : (current ? forecast : actual) / budget * 100;
            String status = utilization > 100 ? "over" : utilization > 92 ? "at-risk" : "on-track";
            budgets.add(new Budget(
                    month.toString(),
                    project.id(),
                    project.name(),
                    project.environment(),
                    round(budget),
                    round(actual),
                    round(forecast),
                    round(utilization),
                    status
            ));
        }
        budgets.sort(Comparator.comparingDouble(Budget::utilizationPct).reversed());
        return budgets;
    }

    public List<String> availableMonths() {
        return actuals.keySet().stream()
                .sorted(Comparator.reverseOrder())
                .limit(14)
                .map(YearMonth::toString)
                .toList();
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
