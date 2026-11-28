package io.finops.api;

import io.finops.data.Dataset;
import io.finops.domain.Anomaly;
import io.finops.domain.Budget;
import io.finops.domain.Recommendation;
import io.finops.service.AnomalyService;
import io.finops.service.BudgetService;
import io.finops.service.RecommendationService;
import io.finops.service.ResourceService;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api")
public class GovernanceController {

    private final RecommendationService recommendationService;
    private final ResourceService resourceService;
    private final AnomalyService anomalyService;
    private final BudgetService budgetService;
    private final Dataset dataset;

    public GovernanceController(RecommendationService recommendationService, ResourceService resourceService,
                                AnomalyService anomalyService, BudgetService budgetService, Dataset dataset) {
        this.recommendationService = recommendationService;
        this.resourceService = resourceService;
        this.anomalyService = anomalyService;
        this.budgetService = budgetService;
        this.dataset = dataset;
    }

    public record RecommendationsResponse(RecommendationService.Summary summary, List<Recommendation> items) {
    }

    @GetMapping("/recommendations")
    public RecommendationsResponse recommendations(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "category", required = false) String category,
            @RequestParam(name = "project", required = false) String project,
            @RequestParam(name = "env", required = false) String environment,
            @RequestParam(name = "service", required = false) String service,
            @RequestParam(name = "minSavings", defaultValue = "0") double minSavings,
            @RequestParam(name = "sort", defaultValue = "savings") String sort) {
        return new RecommendationsResponse(
                recommendationService.summary(),
                recommendationService.list(status, category, project, environment, service, minSavings, sort)
        );
    }

    public record StatusRequest(String status) {
    }

    @PatchMapping("/recommendations/{id}")
    public ResponseEntity<Recommendation> updateStatus(@PathVariable String id,
                                                       @RequestBody StatusRequest request) {
        try {
            Optional<Recommendation> updated = recommendationService.updateStatus(id, request.status());
            return updated.map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().build();
        }
    }

    @GetMapping("/resources")
    public ResourceService.Result resources(
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "project", required = false) String project,
            @RequestParam(name = "env", required = false) String environment,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "maxCpu", required = false) Double maxCpu,
            @RequestParam(name = "minSavings", defaultValue = "0") double minSavings,
            @RequestParam(name = "q", required = false) String q) {
        return resourceService.list(type, project, environment, status, maxCpu, minSavings, q);
    }

    public record AnomalySummary(int total, int high, int medium, int low, double totalDelta) {
    }

    public record AnomaliesResponse(List<Anomaly> items, AnomalySummary summary) {
    }

    @GetMapping("/anomalies")
    public AnomaliesResponse anomalies(
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to,
            @RequestParam(name = "severity", required = false) String severity) {
        LocalDate end = to != null ? LocalDate.parse(to) : dataset.maxDate();
        LocalDate start = from != null ? LocalDate.parse(from) : end.minusDays(90);
        List<String> projectValues = params.get("project");
        List<String> envValues = params.get("env");
        List<Anomaly> items = anomalyService.list(start, end,
                projectValues == null ? java.util.Set.of() : java.util.Set.copyOf(projectValues),
                envValues == null ? java.util.Set.of() : java.util.Set.copyOf(envValues),
                severity);
        int high = (int) items.stream().filter(a -> a.severity().equals("high")).count();
        int medium = (int) items.stream().filter(a -> a.severity().equals("medium")).count();
        int low = (int) items.stream().filter(a -> a.severity().equals("low")).count();
        double totalDelta = items.stream().mapToDouble(Anomaly::delta).sum();
        return new AnomaliesResponse(items, new AnomalySummary(items.size(), high, medium, low, Math.round(totalDelta * 100.0) / 100.0));
    }

    public record BudgetsResponse(String month, double totalBudget, double totalActual, double totalForecast,
                                  List<Budget> items, List<String> months) {
    }

    @GetMapping("/budgets")
    public BudgetsResponse budgets(@RequestParam(name = "month", required = false) String month) {
        YearMonth selected;
        try {
            selected = month == null || month.isBlank() ? budgetService.currentMonth() : YearMonth.parse(month);
        } catch (RuntimeException ex) {
            selected = budgetService.currentMonth();
        }
        List<Budget> items = budgetService.forMonth(selected);
        return new BudgetsResponse(
                selected.toString(),
                Math.round(items.stream().mapToDouble(Budget::budget).sum() * 100.0) / 100.0,
                Math.round(items.stream().mapToDouble(Budget::actual).sum() * 100.0) / 100.0,
                Math.round(items.stream().mapToDouble(Budget::forecast).sum() * 100.0) / 100.0,
                items,
                budgetService.availableMonths()
        );
    }
}
