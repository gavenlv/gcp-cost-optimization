package io.finops.billing;

import com.google.cloud.bigquery.BigQuery;
import com.google.cloud.bigquery.FieldValue;
import com.google.cloud.bigquery.FieldValueList;
import com.google.cloud.bigquery.QueryJobConfiguration;
import com.google.cloud.bigquery.TableResult;
import io.finops.data.BillingSnapshot;
import io.finops.domain.CostRecord;
import io.finops.domain.Resource;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BigQueryBillingLoaderTest {

    @Test
    void reportsWhetherTheBigQuerySourceIsEnabled() {
        BillingProperties properties = new BillingProperties();
        BigQueryBillingLoader loader = new BigQueryBillingLoader(properties, () -> mock(BigQuery.class));

        assertThat(loader.enabled()).isFalse();
        properties.setSource("bigquery");
        assertThat(loader.enabled()).isTrue();
    }

    @Test
    void mapsBillingRowsAndResourceRowsIntoASnapshot() throws InterruptedException {
        BillingProperties properties = billingProperties();
        BigQuery bigQuery = mock(BigQuery.class);
        TableResult costs = result(
                row(Map.ofEntries(
                        Map.entry("usage_date", "2026-11-01"),
                        Map.entry("project_id", "ecom-prod-core"),
                        Map.entry("project_name", "Commerce Core Platform"),
                        Map.entry("environment", "production"),
                        Map.entry("usecase", "checkout"),
                        Map.entry("service", "Compute Engine"),
                        Map.entry("sku", "N2 Instance Core"),
                        Map.entry("region", "eu-west2"),
                        Map.entry("zone", "eu-west2-a"),
                        Map.entry("pricing_model", "commit-1y"),
                        Map.entry("usage", 10.0),
                        Map.entry("unit", "vCPU-hour"),
                        Map.entry("gross_cost", 120.0),
                        Map.entry("credits", 20.0),
                        Map.entry("net_cost", 100.0)
                )),
                row(Map.of(
                        "usage_date", "2026-11-02",
                        "usage", 5.0,
                        "gross_cost", 50.0,
                        "credits", 0.0,
                        "net_cost", 50.0
                ))
        );
        TableResult resources = result(row(Map.ofEntries(
                Map.entry("id", "vm-1"),
                Map.entry("name", "checkout-api-01"),
                Map.entry("type", "VM"),
                Map.entry("project_id", "ecom-prod-core"),
                Map.entry("project_name", "Commerce Core Platform"),
                Map.entry("environment", "production"),
                Map.entry("usecase", "checkout"),
                Map.entry("region", "eu-west2"),
                Map.entry("zone", "eu-west2-a"),
                Map.entry("status", "RUNNING"),
                Map.entry("cpu_pct", 12.5),
                Map.entry("disk_used_pct", 40.0),
                Map.entry("last_active_days", 30.0),
                Map.entry("monthly_cost", 250.0),
                Map.entry("machine_type", "n2-standard-8"),
                Map.entry("finding", "Under-utilised"),
                Map.entry("recommendation", "Downsize"),
                Map.entry("potential_savings", 100.0),
                Map.entry("rule_id", "rightsize-vm")
        )));
        when(bigQuery.query(any(QueryJobConfiguration.class))).thenReturn(costs, resources);

        BillingSnapshot snapshot = new BigQueryBillingLoader(properties, () -> bigQuery).load();

        assertThat(snapshot.source()).isEqualTo("bigquery");
        assertThat(snapshot.capturedAt()).isNotNull();
        assertThat(snapshot.minDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(snapshot.maxDate()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(snapshot.records()).hasSize(2);

        CostRecord first = snapshot.records().getFirst();
        assertThat(first.date()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(first.projectId()).isEqualTo("ecom-prod-core");
        assertThat(first.projectName()).isEqualTo("Commerce Core Platform");
        assertThat(first.environment()).isEqualTo("production");
        assertThat(first.service()).isEqualTo("Compute Engine");
        assertThat(first.pricingModel()).isEqualTo("commit-1y");
        assertThat(first.unitPrice()).isEqualTo(10.0);
        assertThat(first.grossCost()).isEqualTo(120.0);
        assertThat(first.credits()).isEqualTo(20.0);
        assertThat(first.cost()).isEqualTo(100.0);

        CostRecord fallback = snapshot.records().get(1);
        assertThat(fallback.projectId()).isEqualTo("unknown");
        assertThat(fallback.projectName()).isEqualTo("unknown");
        assertThat(fallback.environment()).isEqualTo("unknown");
        assertThat(fallback.usecase()).isEqualTo("unknown");
        assertThat(fallback.service()).isEqualTo("Unknown");
        assertThat(fallback.pricingModel()).isEqualTo("on-demand");
        assertThat(fallback.unitPrice()).isEqualTo(10.0);

        assertThat(snapshot.projects()).containsKeys("ecom-prod-core", "unknown");
        assertThat(snapshot.projects().get("unknown").owner()).isEqualTo("Unassigned");

        assertThat(snapshot.resources()).hasSize(1);
        Resource resource = snapshot.resources().getFirst();
        assertThat(resource.id()).isEqualTo("vm-1");
        assertThat(resource.cpuPct()).isEqualTo(12.5);
        assertThat(resource.memoryPct()).isNull();
        assertThat(resource.diskUsedPct()).isEqualTo(40.0);
        assertThat(resource.lastActiveDays()).isEqualTo(30);
        assertThat(resource.monthlyCost()).isEqualTo(250.0);
        assertThat(resource.potentialSavings()).isEqualTo(100.0);
        assertThat(resource.ruleId()).isEqualTo("rightsize-vm");
    }

    @Test
    void keepsBillingRowsWhenTheResourceTableIsUnavailable() throws InterruptedException {
        BillingProperties properties = billingProperties();
        BigQuery bigQuery = mock(BigQuery.class);
        TableResult costs = result(row(Map.of("usage_date", "2026-11-01", "net_cost", 10.0, "usage", 1.0)));
        when(bigQuery.query(any(QueryJobConfiguration.class)))
                .thenReturn(costs)
                .thenThrow(new RuntimeException("resource snapshot missing"));

        BillingSnapshot snapshot = new BigQueryBillingLoader(properties, () -> bigQuery).load();

        assertThat(snapshot.records()).hasSize(1);
        assertThat(snapshot.resources()).isEmpty();
    }

    @Test
    void skipsRowsWithoutAUsageDate() throws InterruptedException {
        BillingProperties properties = billingProperties();
        BigQuery bigQuery = mock(BigQuery.class);
        TableResult costs = result(row(Map.of("net_cost", 10.0)));
        TableResult resources = result();
        when(bigQuery.query(any(QueryJobConfiguration.class))).thenReturn(costs, resources);

        BillingSnapshot snapshot = new BigQueryBillingLoader(properties, () -> bigQuery).load();

        assertThat(snapshot.records()).isEmpty();
        assertThat(snapshot.minDate()).isNotNull();
    }

    @Test
    void rethrowsInterruptionsAsIllegalState() throws InterruptedException {
        BillingProperties properties = billingProperties();
        BigQuery bigQuery = mock(BigQuery.class);
        when(bigQuery.query(any(QueryJobConfiguration.class))).thenThrow(new InterruptedException("stop"));

        try {
            assertThatThrownBy(() -> new BigQueryBillingLoader(properties, () -> bigQuery).load())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("interrupted");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static BillingProperties billingProperties() {
        BillingProperties properties = new BillingProperties();
        properties.setSource("bigquery");
        properties.getGcp().setProjectId("test-project");
        return properties;
    }

    private static TableResult result(FieldValueList... rows) {
        TableResult result = mock(TableResult.class);
        when(result.iterateAll()).thenReturn(List.of(rows));
        return result;
    }

    private static FieldValueList row(Map<String, Object> values) {
        FieldValueList row = mock(FieldValueList.class);
        when(row.get(anyString())).thenAnswer(invocation -> field(values.get(invocation.getArgument(0, String.class))));
        return row;
    }

    private static FieldValue field(Object value) {
        if (value == null) {
            return null;
        }
        FieldValue field = mock(FieldValue.class);
        when(field.isNull()).thenReturn(false);
        if (value instanceof Number number) {
            when(field.getDoubleValue()).thenReturn(number.doubleValue());
        } else {
            when(field.getStringValue()).thenReturn(String.valueOf(value));
        }
        return field;
    }
}
