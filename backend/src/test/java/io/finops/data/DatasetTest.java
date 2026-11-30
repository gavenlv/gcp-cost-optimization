package io.finops.data;

import io.finops.domain.CostRecord;
import io.finops.domain.Resource;
import io.finops.domain.ResourceDetail;
import io.finops.support.TestData;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatasetTest {

    @Test
    void bootstrapsADeterministicSyntheticWarehouse() {
        Dataset dataset = new Dataset();

        assertThat(dataset.source()).isEqualTo("synthetic");
        assertThat(dataset.minDate()).isEqualTo(Dataset.DATA_START);
        assertThat(dataset.maxDate()).isEqualTo(Dataset.DATA_END);
        assertThat(dataset.projects()).hasSize(8);
        assertThat(dataset.records()).hasSizeGreaterThan(50_000);
        assertThat(dataset.resources()).isNotEmpty();
        assertThat(dataset.records()).allSatisfy(record -> {
            assertThat(record.date()).isBetween(Dataset.DATA_START, Dataset.DATA_END);
            assertThat(record.projectId()).isNotBlank();
            assertThat(record.service()).isNotBlank();
            assertThat(record.grossCost() - record.credits()).isCloseTo(record.cost(), org.assertj.core.api.Assertions.within(0.02));
        });
        assertThat(dataset.resources()).allMatch(resource -> resource.potentialSavings() >= 0);
        assertThat(dataset.inventoryCount("ecom-prod-core", "VM")).isEqualTo(12);
        assertThat(dataset.inventoryCount("ecom-prod-core", "BUCKET")).isEqualTo(1);
        assertThat(dataset.inventoryCount("ecom-prod-core", "CLOUD_SQL")).isEqualTo(2);
        assertThat(dataset.inventoryCount("ecom-prod-shared", "LOGGING_BUCKET")).isEqualTo(1);
        assertThat(dataset.inventoryDetails()).isNotEmpty();
        assertThat(dataset.inventoryDetails()).extracting(ResourceDetail::service)
                .contains("Compute Engine", "Cloud Storage", "Cloud SQL", "Cloud Logging");
        assertThat(dataset.inventoryDetails()).allSatisfy(detail ->
                assertThat(detail.labels()).containsKey("env"));
    }

    @Test
    void syntheticDataIsDeterministicAcrossInstances() {
        Dataset first = new Dataset();
        Dataset second = new Dataset();

        assertThat(first.records().size()).isEqualTo(second.records().size());
        CostRecord left = first.records().get(123);
        CostRecord right = second.records().get(123);
        assertThat(left).isEqualTo(right);
    }

    @Test
    void applyReplacesTheSnapshot() {
        Dataset dataset = new Dataset();
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 1, 31);
        CostRecord record = TestData.cost(LocalDate.of(2026, 1, 15), "p", "Compute Engine", 42);
        Resource resource = TestData.resource("vm", "VM", "p", "production", 5.0, 100, 20, "idle-vm");

        dataset.apply(new BillingSnapshot(List.of(record), List.of(resource),
                Map.of("p", new Dataset.ProjectInfo("p", "P", "production", "owner", "CC")),
                from, to, "bigquery", Instant.parse("2026-02-01T00:00:00Z")));

        assertThat(dataset.source()).isEqualTo("bigquery");
        assertThat(dataset.minDate()).isEqualTo(from);
        assertThat(dataset.maxDate()).isEqualTo(to);
        assertThat(dataset.records()).containsExactly(record);
        assertThat(dataset.resources()).containsExactly(resource);
        assertThat(dataset.projects()).containsOnlyKeys("p");
        assertThat(dataset.inventoryCount("p", "VM")).isEqualTo(1);
        assertThat(dataset.inventoryCount("p", "BUCKET")).isZero();
    }

    @Test
    void exposesImmutableCollections() {
        Dataset dataset = new Dataset();

        assertThatThrownBy(() -> dataset.records().add(null))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> dataset.projects().put("x", null))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
