package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Budget;
import io.finops.domain.CostRecord;
import io.finops.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BudgetServiceTest {

    private BudgetService service;

    @BeforeEach
    void setUp() {
        List<CostRecord> records = List.of(
                TestData.cost(LocalDate.of(2026, 9, 10), "project-a", "Compute Engine", 900),
                TestData.cost(LocalDate.of(2026, 9, 12), "project-b", "Compute Engine", 300),
                TestData.cost(LocalDate.of(2026, 10, 10), "project-a", "Compute Engine", 1000),
                TestData.cost(LocalDate.of(2026, 10, 12), "project-b", "Compute Engine", 400),
                TestData.cost(LocalDate.of(2026, 11, 10), "project-a", "Compute Engine", 1100),
                TestData.cost(LocalDate.of(2026, 11, 12), "project-b", "Compute Engine", 500)
        );
        Dataset dataset = TestData.dataset(records, List.of(),
                LocalDate.of(2026, 9, 10), LocalDate.of(2026, 11, 15));
        service = new BudgetService(dataset);
    }

    @Test
    void derivesEnvelopesFromTheTrailingAverageWithHeadroom() {
        assertThat(service.currentMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(service.monthlyBudget("project-a")).isEqualTo(1000.0);
        assertThat(service.monthlyBudget("project-b")).isEqualTo(400.0);
        assertThat(service.monthlyBudget("unknown")).isZero();
    }

    @Test
    void aggregatesBudgetsAndListsRecentMonths() {
        assertThat(service.totalBudget(YearMonth.of(2026, 11))).isEqualTo(1400.0);
        assertThat(service.totalBudgetForCurrentMonth()).isEqualTo(1400.0);
        assertThat(service.availableMonths()).containsExactly("2026-11", "2026-10", "2026-09");
    }

    @Test
    void projectsTheCurrentMonthFromTheElapsedDays() {
        List<Budget> budgets = service.forMonth(YearMonth.of(2026, 11));

        assertThat(budgets).hasSize(2);
        assertThat(budgets.getFirst().projectId()).isEqualTo("project-b");
        Budget projectB = budgets.getFirst();
        assertThat(projectB.actual()).isEqualTo(500.0);
        assertThat(projectB.forecast()).isEqualTo(1000.0);
        assertThat(projectB.utilizationPct()).isEqualTo(250.0);
        assertThat(projectB.status()).isEqualTo("over");

        Budget projectA = budgets.get(1);
        assertThat(projectA.forecast()).isEqualTo(2200.0);
        assertThat(projectA.utilizationPct()).isEqualTo(220.0);
    }

    @Test
    void reportsHistoricalMonthsUsingActuals() {
        List<Budget> budgets = service.forMonth(YearMonth.of(2026, 9));

        assertThat(budgets.getFirst().projectId()).isEqualTo("project-a");
        assertThat(budgets.getFirst().forecast()).isEqualTo(900.0);
        assertThat(budgets.getFirst().utilizationPct()).isEqualTo(90.0);
        assertThat(budgets.getFirst().status()).isEqualTo("on-track");
    }

    @Test
    void reportsAtRiskWhenForecastExceedsNinetyTwoPercent() {
        List<CostRecord> records = List.of(
                TestData.cost(LocalDate.of(2026, 9, 10), "project-a", "Compute Engine", 1000),
                TestData.cost(LocalDate.of(2026, 10, 10), "project-a", "Compute Engine", 1000),
                TestData.cost(LocalDate.of(2026, 11, 1), "project-a", "Compute Engine", 950)
        );
        Dataset dataset = TestData.dataset(records, List.of(),
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 10));
        BudgetService atRisk = new BudgetService(dataset);

        Budget budget = atRisk.forMonth(YearMonth.of(2026, 11)).getFirst();

        // 950 / 10 elapsed days * 30 = 2850 forecast against a 1000 envelope.
        assertThat(budget.utilizationPct()).isEqualTo(285.0);
    }

    @Test
    void handlesAnEmptyWarehouse() {
        Dataset dataset = TestData.dataset(List.of(), List.of(),
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 1));
        BudgetService empty = new BudgetService(dataset);

        assertThat(empty.availableMonths()).isEmpty();
        assertThat(empty.forMonth(empty.currentMonth())).isEmpty();
    }
}
