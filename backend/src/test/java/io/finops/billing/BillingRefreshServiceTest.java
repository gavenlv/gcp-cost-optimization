package io.finops.billing;

import io.finops.data.BillingSnapshot;
import io.finops.data.Dataset;
import io.finops.domain.CostRecord;
import io.finops.service.AnalyticsService;
import io.finops.service.AnomalyService;
import io.finops.service.BudgetService;
import io.finops.service.RecommendationService;
import io.finops.support.TestData;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BillingRefreshServiceTest {

    private final Dataset dataset = new Dataset();
    private final BigQueryBillingLoader loader = mock(BigQueryBillingLoader.class);
    private final BudgetService budgetService = mock(BudgetService.class);
    private final AnomalyService anomalyService = mock(AnomalyService.class);
    private final RecommendationService recommendationService = mock(RecommendationService.class);
    private final AnalyticsService analyticsService = mock(AnalyticsService.class);

    @Test
    void initialisesSyntheticStatusWithoutTouchingBigQuery() {
        BillingProperties properties = new BillingProperties();
        when(loader.enabled()).thenReturn(false);
        BillingRefreshService service = service(properties);

        service.initialize();

        BillingRefreshService.Status status = service.status();
        assertThat(status.source()).isEqualTo("synthetic");
        assertThat(status.configuredSource()).isEqualTo("synthetic");
        assertThat(status.enabled()).isFalse();
        assertThat(status.lineItems()).isEqualTo(dataset.records().size());
        assertThat(status.lastError()).isNull();
        assertThat(status.lastRefreshed()).isNotNull();
        verify(loader, never()).load();
    }

    @Test
    void reusesTheCurrentSnapshotWhenTheSourceIsSynthetic() {
        BillingProperties properties = new BillingProperties();
        when(loader.enabled()).thenReturn(false);
        BillingRefreshService service = service(properties);

        BillingRefreshService.Status status = service.refresh();

        assertThat(status.enabled()).isFalse();
        assertThat(status.source()).isEqualTo("synthetic");
        assertThat(status.lineItems()).isEqualTo(dataset.records().size());
        assertThat(status.durationMs()).isZero();
        verify(loader, never()).load();
        verify(budgetService, never()).rebuild();
    }

    @Test
    void swapsTheSnapshotAndRebuildsEveryDerivedView() {
        BillingProperties properties = new BillingProperties();
        properties.setSource("bigquery");
        when(loader.enabled()).thenReturn(true);
        BillingSnapshot snapshot = snapshot();
        when(loader.load()).thenReturn(snapshot);
        BillingRefreshService service = service(properties);

        BillingRefreshService.Status status = service.refresh();

        assertThat(status.enabled()).isTrue();
        assertThat(status.source()).isEqualTo("bigquery");
        assertThat(status.lineItems()).isEqualTo(1);
        assertThat(status.lastError()).isNull();
        assertThat(status.lastRefreshed()).isEqualTo(snapshot.capturedAt());
        assertThat(dataset.records()).hasSize(1);
        assertThat(dataset.source()).isEqualTo("bigquery");
        verify(budgetService).rebuild();
        verify(anomalyService).rebuild();
        verify(recommendationService).rebuild();
        verify(analyticsService).refresh();
    }

    @Test
    void reportsFailuresAndKeepsThePreviousSnapshot() {
        BillingProperties properties = new BillingProperties();
        properties.setSource("bigquery");
        when(loader.enabled()).thenReturn(true);
        when(loader.load()).thenThrow(new IllegalStateException("BigQuery unavailable"));
        BillingRefreshService service = service(properties);
        int before = dataset.records().size();

        BillingRefreshService.Status status = service.refresh();

        assertThat(status.enabled()).isTrue();
        assertThat(status.source()).isEqualTo("synthetic");
        assertThat(status.lastError()).isEqualTo("BigQuery unavailable");
        assertThat(status.lineItems()).isEqualTo(before);
        assertThat(dataset.records()).hasSize(before);
        verify(budgetService, never()).rebuild();
    }

    @Test
    void statusBeforeInitialisationDescribesTheWarehouse() {
        when(loader.enabled()).thenReturn(false);

        BillingRefreshService.Status status = service(new BillingProperties()).status();

        assertThat(status.source()).isEqualTo("synthetic");
        assertThat(status.lineItems()).isEqualTo(dataset.records().size());
        assertThat(status.lastRefreshed()).isNull();
        assertThat(status.lastAttempt()).isNull();
    }

    @Test
    void scheduledRefreshOnlyPullsWhenBigQueryIsEnabled() {
        BillingProperties disabled = new BillingProperties();
        when(loader.enabled()).thenReturn(false);
        service(disabled).scheduledRefresh();
        verify(loader, never()).load();

        BillingProperties enabled = new BillingProperties();
        enabled.setSource("bigquery");
        when(loader.enabled()).thenReturn(true);
        when(loader.load()).thenReturn(snapshot());
        service(enabled).scheduledRefresh();
        verify(loader).load();
    }

    private BillingRefreshService service(BillingProperties properties) {
        return new BillingRefreshService(dataset, loader, properties, budgetService, anomalyService,
                recommendationService, analyticsService);
    }

    private static BillingSnapshot snapshot() {
        CostRecord record = TestData.cost(LocalDate.of(2026, 11, 1), "p", "Compute Engine", 10);
        return new BillingSnapshot(List.of(record), List.of(),
                Map.of("p", new Dataset.ProjectInfo("p", "P", "production", "owner", "CC")),
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 1), "bigquery", Instant.now());
    }
}
