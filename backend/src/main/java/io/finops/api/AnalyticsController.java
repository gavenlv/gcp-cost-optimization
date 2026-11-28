package io.finops.api;

import io.finops.data.Dataset;
import io.finops.domain.CostFilter;
import io.finops.domain.CostRecord;
import io.finops.service.AnalyticsService;
import io.finops.util.Csv;
import io.finops.util.FilterParser;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api")
public class AnalyticsController {

    private final AnalyticsService analytics;
    private final Dataset dataset;

    public AnalyticsController(AnalyticsService analytics, Dataset dataset) {
        this.analytics = analytics;
        this.dataset = dataset;
    }

    @GetMapping("/meta")
    public AnalyticsService.FilterOptions meta() {
        return analytics.options();
    }

    @GetMapping("/overview")
    public AnalyticsService.Overview overview(@RequestParam MultiValueMap<String, String> params) {
        return analytics.overview(FilterParser.parse(params, dataset.maxDate()));
    }

    @GetMapping("/costs/series")
    public AnalyticsService.SeriesResult series(
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(name = "groupBy", required = false) List<String> groupBy,
            @RequestParam(name = "granularity", defaultValue = "month") String granularity,
            @RequestParam(name = "top", defaultValue = "8") int top) {
        List<String> dimensions = groupBy == null || groupBy.isEmpty()
                ? List.of("service")
                : groupBy.stream().filter(d -> !"none".equals(d)).toList();
        return analytics.series(FilterParser.parse(params, dataset.maxDate()), dimensions, granularity, top);
    }

    @GetMapping("/costs/table")
    public List<AnalyticsService.TableRow> table(
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(name = "dimension", defaultValue = "service") String dimension,
            @RequestParam(name = "limit", defaultValue = "25") int limit) {
        return analytics.table(FilterParser.parse(params, dataset.maxDate()), dimension, limit);
    }

    @GetMapping("/costs/records")
    public AnalyticsService.RecordsPage records(
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "25") int size,
            @RequestParam(name = "sort", defaultValue = "cost-desc") String sort) {
        return analytics.records(FilterParser.parse(params, dataset.maxDate()), page, size, sort);
    }

    @GetMapping(value = "/costs/export.csv", produces = "text/csv")
    public void export(@RequestParam MultiValueMap<String, String> params,
                       HttpServletResponse response) throws IOException {
        CostFilter filter = FilterParser.parse(params, dataset.maxDate());
        List<CostRecord> rows = analytics.filtered(filter).stream().limit(200_000).toList();

        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"gcp-costs-" + filter.from() + "-to-" + filter.to() + ".csv\"");

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append(Csv.row("date", "project_id", "project_name", "environment", "usecase", "service", "sku",
                "region", "zone", "pricing_model", "usage", "unit", "unit_price", "gross_cost_eur",
                "credits_eur", "cost_eur"));
        for (CostRecord r : rows) {
            sb.append(Csv.row(r.date(), r.projectId(), r.projectName(), r.environment(), r.usecase(),
                    r.service(), r.sku(), r.region(), r.zone(), r.pricingModel(), r.usage(), r.unit(),
                    r.unitPrice(), r.grossCost(), r.credits(), r.cost()));
        }
        response.getWriter().write(sb.toString());
    }

    @GetMapping("/deployment")
    public List<AnalyticsService.DeploymentRegion> deployment() {
        return analytics.options().deploymentRegions();
    }

    @GetMapping("/dataset/summary")
    public DatasetSummary datasetSummary() {
        return new DatasetSummary(
                dataset.minDate(),
                dataset.maxDate(),
                analytics.options().lineItems(),
                analytics.options().projects().size(),
                "EUR"
        );
    }

    public record DatasetSummary(java.time.LocalDate from, java.time.LocalDate to, long lineItems,
                                 int projects, String currency) {
    }
}
