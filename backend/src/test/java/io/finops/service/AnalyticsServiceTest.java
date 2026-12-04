package io.finops.service;

import io.finops.data.BillingSnapshot;
import io.finops.data.Dataset;
import io.finops.domain.CostFilter;
import io.finops.domain.CostRecord;
import io.finops.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AnalyticsServiceTest {

    private Dataset dataset;
    private AnalyticsService analytics;

    @BeforeEach
    void setUp() {
        dataset = new Dataset();
        BudgetService budgets = new BudgetService(dataset);
        RecommendationService recommendations = new RecommendationService(new RecommendationCatalogueFactory(dataset));
        AnomalyService anomalies = new AnomalyService(dataset);
        analytics = new AnalyticsService(dataset, budgets, recommendations, anomalies,
                new FilterOptionsProvider(dataset, budgets));
    }

    // ------------------------------------------------------------------
    // Reference data
    // ------------------------------------------------------------------

    @Test
    void exposesFilterOptionsForTheWholeWarehouse() {
        AnalyticsService.FilterOptions options = analytics.options();

        assertThat(options.currency()).isEqualTo("USD");
        assertThat(options.minDate()).isEqualTo(Dataset.DATA_START);
        assertThat(options.maxDate()).isEqualTo(Dataset.DATA_END);
        assertThat(options.lineItems()).isEqualTo(dataset.records().size());
        assertThat(options.projects()).hasSize(8);
        assertThat(options.environments()).containsExactly("development", "production", "staging", "test");
        assertThat(options.zones()).contains("eu-west2-a", "eu-west1-a", "regional");
        assertThat(options.pricingModels()).contains("on-demand", "commit-1y", "commit-3y", "sustained",
                "spot", "autopilot", "edition");
        assertThat(options.deploymentRegions())
                .extracting(AnalyticsService.DeploymentRegion::id)
                .containsExactly("eu-west2", "eu-west1");
        assertThat(options.deploymentRegions().getFirst().role()).isEqualTo("Primary");
        assertThat(options.availableMonths()).hasSize(14);
        assertThat(options.availableMonths().getFirst()).isEqualTo("2026-11");
    }

    @Test
    void recomputesOptionsWhenTheSnapshotChanges() {
        CostRecord single = TestData.cost(LocalDate.of(2026, 1, 3), "p", "Compute Engine", 12);
        dataset.apply(new BillingSnapshot(List.of(single), List.of(),
                Map.of("p", new Dataset.ProjectInfo("p", "P", "production", "owner", "CC")),
                LocalDate.of(2026, 1, 3), LocalDate.of(2026, 1, 3), "test", Instant.now()));

        analytics.refresh();

        assertThat(analytics.options().lineItems()).isEqualTo(1);
        assertThat(analytics.options().minDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(analytics.options().projects()).hasSize(1);
    }

    // ------------------------------------------------------------------
    // Overview
    // ------------------------------------------------------------------

    @Test
    void computesKpisTrendAndBreakdowns() {
        CostFilter filter = range("2026-10-01", "2026-11-28");

        AnalyticsService.Overview overview = analytics.overview(filter);

        double expectedTotal = sumBetween(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 28), Set.of());
        assertThat(overview.from()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(overview.to()).isEqualTo(LocalDate.of(2026, 11, 28));
        assertThat(overview.kpis().totalCost()).isEqualTo(round(expectedTotal));
        assertThat(overview.kpis().days()).isEqualTo(59);
        assertThat(overview.kpis().avgDaily()).isEqualTo(round(expectedTotal / 59));
        assertThat(overview.trend()).hasSize(59);
        assertThat(overview.trend().getFirst().date()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(overview.trend().getLast().date()).isEqualTo(LocalDate.of(2026, 11, 28));

        double trendTotal = overview.trend().stream().mapToDouble(AnalyticsService.TrendPoint::cost).sum();
        assertThat(trendTotal).isCloseTo(round(expectedTotal), within(2.0));

        double expectedPrevious = sumBetween(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 9, 30), Set.of());
        assertThat(overview.kpis().previousCost()).isEqualTo(round(expectedPrevious));
        assertThat(overview.kpis().changePct())
                .isEqualTo(round((expectedTotal - expectedPrevious) / expectedPrevious * 100));

        assertThat(overview.kpis().openRecommendations()).isPositive();
        assertThat(overview.kpis().savingsPotential()).isPositive();
        assertThat(overview.kpis().idleResources()).isPositive();
        assertThat(overview.kpis().committedCoveragePct()).isBetween(0.0, 100.0);
        assertThat(overview.kpis().budgetUtilizationPct()).isPositive();

        assertThat(overview.monthlyTrend()).hasSize(12);
        assertThat(overview.monthlyTrend().getFirst().period()).isEqualTo("2025-12");
        assertThat(overview.monthlyTrend().getLast().period()).isEqualTo("2026-11");
        assertThat(overview.anomalies()).hasSizeLessThanOrEqualTo(6);
        assertThat(overview.recommendations()).hasSizeLessThanOrEqualTo(6);
    }

    @Test
    void breakdownsAreSortedByCostAndCoverTheWholeSpend() {
        AnalyticsService.Overview overview = analytics.overview(range("2026-11-01", "2026-11-28"));

        assertThat(overview.byService()).isNotEmpty();
        List<Double> serviceCosts = overview.byService().stream().map(AnalyticsService.Slice::cost).toList();
        assertThat(serviceCosts).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(overview.byService().getFirst().label()).isNotBlank();
        assertThat(overview.byService().getFirst().changePct()).isFinite();

        double topShare = overview.byService().stream().mapToDouble(AnalyticsService.Slice::share).sum();
        assertThat(topShare).isBetween(60.0, 100.0);

        assertThat(overview.byEnvironment()).extracting(AnalyticsService.Slice::label)
                .contains("Production", "Staging", "Development");
        assertThat(overview.byProject()).hasSizeLessThanOrEqualTo(8);
        assertThat(overview.byRegion()).extracting(AnalyticsService.Slice::label)
                .contains("eu-west2 · London");
        assertThat(overview.byPricingModel()).extracting(AnalyticsService.Slice::label)
                .contains("On-demand");
        assertThat(overview.byUsecase()).isNotEmpty();
    }

    @Test
    void overviewRespectsProjectFilters() {
        CostFilter filtered = new CostFilter(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28),
                Set.of("ecom-prod-core"), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null);

        AnalyticsService.Overview overview = analytics.overview(filtered);

        double expected = sumBetween(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28), Set.of("ecom-prod-core"));
        assertThat(overview.kpis().totalCost()).isEqualTo(round(expected));
        assertThat(overview.byProject()).hasSize(1);
        assertThat(overview.kpis().totalCost()).isLessThan(analytics.overview(range("2026-11-01", "2026-11-28"))
                .kpis().totalCost());
    }

    @Test
    void handlesRangesWithoutAnyBillingLines() {
        AnalyticsService.Overview overview = analytics.overview(range("2024-01-01", "2024-01-31"));

        assertThat(overview.kpis().totalCost()).isZero();
        assertThat(overview.kpis().previousCost()).isZero();
        assertThat(overview.kpis().changePct()).isZero();
        assertThat(overview.kpis().avgDaily()).isZero();
        assertThat(overview.kpis().committedCoveragePct()).isZero();
        assertThat(overview.trend()).hasSize(31).allMatch(point -> point.cost() == 0);
        assertThat(overview.anomalies()).isEmpty();
        assertThat(overview.recommendations()).hasSize(6);
    }

    // ------------------------------------------------------------------
    // Series
    // ------------------------------------------------------------------

    @Test
    void buildsMonthlySeriesWithAnOtherBucket() {
        CostFilter filter = range("2026-09-01", "2026-11-28");

        AnalyticsService.SeriesResult result = analytics.series(filter, List.of("service"), "month", 3);

        assertThat(result.granularity()).isEqualTo("month");
        assertThat(result.periods()).containsExactly("2026-09", "2026-10", "2026-11");
        assertThat(result.groups()).hasSize(4);
        assertThat(result.groups().getLast().label()).startsWith("Other (");
        assertThat(result.lineCount()).isEqualTo(analytics.filtered(filter).size());
        assertThat(result.grandTotal()).isEqualTo(round(sumBetween(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 28), Set.of())));
        assertThat(result.groups()).allSatisfy(group -> assertThat(group.points()).hasSize(3));
        assertThat(result.groups().subList(0, result.groups().size() - 1))
                .allSatisfy(group -> assertThat(group.parts()).containsKey("service"));
        double shares = result.groups().stream().mapToDouble(AnalyticsService.SeriesGroup::share).sum();
        assertThat(shares).isCloseTo(100.0, within(1.0));
    }

    @Test
    void buildsDailyAndWeeklySeries() {
        CostFilter filter = range("2026-09-01", "2026-11-28");

        AnalyticsService.SeriesResult daily = analytics.series(filter, List.of("service"), "day", 0);
        assertThat(daily.granularity()).isEqualTo("day");
        assertThat(daily.periods()).hasSize(89);
        assertThat(daily.groups()).allMatch(group -> group.points().size() == 89);

        AnalyticsService.SeriesResult weekly = analytics.series(filter, List.of("project"), "week", 5);
        assertThat(weekly.granularity()).isEqualTo("week");
        assertThat(weekly.periods()).hasSize(13);
    }

    @Test
    void supportsCompositeDimensionsAndFallsBackForUnknownOnes() {
        CostFilter filter = range("2026-10-01", "2026-11-28");

        AnalyticsService.SeriesResult composite = analytics.series(filter, List.of("project", "service"), "month", 2);
        assertThat(composite.groups()).isNotEmpty();
        assertThat(composite.groups().getFirst().parts()).containsKeys("project", "service");
        assertThat(composite.groups().getFirst().key()).contains(" · ");

        AnalyticsService.SeriesResult unknown = analytics.series(filter, List.of("not-a-dimension"), "month", 5);
        assertThat(unknown.groups()).hasSize(1);
        assertThat(unknown.groups().getFirst().key()).isEqualTo("All spend");
    }

    @Test
    void limitsToASingleGroupPlusOtherWhenTopIsOne() {
        AnalyticsService.SeriesResult result = analytics.series(range("2026-10-01", "2026-11-28"),
                List.of("service"), "month", 1);

        assertThat(result.groups()).hasSize(2);
        assertThat(result.groups().getLast().label()).contains("groups)");
    }

    // ------------------------------------------------------------------
    // Drilldown table
    // ------------------------------------------------------------------

    @Test
    void buildsDrilldownRowsWithSparksAndShares() {
        List<AnalyticsService.TableRow> rows = analytics.table(range("2026-11-01", "2026-11-28"), "project", 3);

        assertThat(rows).hasSize(3);
        List<Double> costs = rows.stream().map(AnalyticsService.TableRow::cost).toList();
        assertThat(costs).isSortedAccordingTo(Comparator.reverseOrder());
        AnalyticsService.TableRow first = rows.getFirst();
        assertThat(first.label()).isNotBlank();
        assertThat(first.lineItems()).isPositive();
        assertThat(first.spark()).hasSizeLessThanOrEqualTo(8);
        assertThat(first.share()).isBetween(0.0, 100.0);
        assertThat(first.avgDaily()).isCloseTo(first.cost() / 28, within(0.02));
    }

    @Test
    void defaultsToServiceForUnknownDimensionsAndSupportsUnlimitedRows() {
        List<AnalyticsService.TableRow> rows = analytics.table(range("2026-11-01", "2026-11-28"), "bogus", 2);
        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst().key()).isNotBlank();
        assertThat(rows.getFirst().label()).isNotBlank();

        List<AnalyticsService.TableRow> all = analytics.table(range("2026-11-01", "2026-11-28"), "project", 0);
        assertThat(all).hasSize(8);
    }

    @Test
    void treatsBlankZonesAsRegionalInTables() {
        List<AnalyticsService.TableRow> rows = analytics.table(range("2026-11-01", "2026-11-28"), "zone", 50);

        assertThat(rows).extracting(AnalyticsService.TableRow::key).contains("regional");
    }

    // ------------------------------------------------------------------
    // Raw records
    // ------------------------------------------------------------------

    @Test
    void paginatesAndSortsRawRecords() {
        CostFilter filter = range("2026-11-01", "2026-11-28");
        int total = analytics.filtered(filter).size();

        AnalyticsService.RecordsPage first = analytics.records(filter, 0, 5, "cost-desc");
        assertThat(first.total()).isEqualTo(total);
        assertThat(first.items()).hasSize(5);
        assertThat(first.sort()).isEqualTo("cost-desc");
        assertThat(first.totalCost()).isEqualTo(round(sumBetween(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28), Set.of())));
        assertThat(first.items().getFirst().cost()).isGreaterThanOrEqualTo(first.items().getLast().cost());

        assertThat(analytics.records(filter, 0, 5, "cost-asc").items().getFirst().cost())
                .isLessThanOrEqualTo(analytics.records(filter, 0, 5, "cost-asc").items().getLast().cost());
        assertThat(analytics.records(filter, 0, 3, "date-asc").items().getFirst().date())
                .isEqualTo(LocalDate.of(2026, 11, 1));

        List<Double> usage = analytics.records(filter, 0, 20, "usage-desc").items().stream()
                .map(CostRecord::usage).toList();
        assertThat(usage).isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    void clampsPaginationInputs() {
        CostFilter filter = range("2026-11-01", "2026-11-28");

        assertThat(analytics.records(filter, 0, 0, "cost-desc").size()).isEqualTo(1);
        assertThat(analytics.records(filter, 0, 500, "cost-desc").size()).isEqualTo(200);
        AnalyticsService.RecordsPage beyond = analytics.records(filter, 99_999, 25, "cost-desc");
        assertThat(beyond.items()).isEmpty();
        assertThat(beyond.page()).isEqualTo(99_999);
        assertThat(analytics.records(filter, -4, 10, "cost-desc").page()).isZero();
        assertThat(analytics.records(filter, 0, 10, "mystery").sort()).isEqualTo("mystery");
    }

    @Test
    void filtersRecordsByFreeText() {
        CostFilter filter = new CostFilter(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28),
                Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), "bigquery");

        List<CostRecord> rows = analytics.filtered(filter);

        assertThat(rows).isNotEmpty().allMatch(record -> record.service().equals("BigQuery"));
    }

    @Test
    void humanizesLabels() {
        assertThat(AnalyticsService.humanize("production")).isEqualTo("Production");
        assertThat(AnalyticsService.humanize("pre-prod_validation")).isEqualTo("Pre Prod Validation");
        assertThat(AnalyticsService.humanize("--a--b--")).isEqualTo("A B");
        assertThat(AnalyticsService.humanize(null)).isEmpty();
        assertThat(AnalyticsService.humanize("  ")).isEmpty();
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static CostFilter range(String from, String to) {
        return new CostFilter(LocalDate.parse(from), LocalDate.parse(to),
                Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null);
    }

    private double sumBetween(LocalDate from, LocalDate to, Set<String> projects) {
        return dataset.records().stream()
                .filter(record -> !record.date().isBefore(from) && !record.date().isAfter(to))
                .filter(record -> projects.isEmpty() || projects.contains(record.projectId()))
                .mapToDouble(CostRecord::cost)
                .sum();
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
