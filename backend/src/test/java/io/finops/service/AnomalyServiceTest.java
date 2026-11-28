package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Anomaly;
import io.finops.domain.CostRecord;
import io.finops.support.TestData;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AnomalyServiceTest {

    private static AnomalyService serviceWithSpike() {
        List<CostRecord> records = new ArrayList<>();
        LocalDate start = LocalDate.of(2026, 2, 19);
        for (LocalDate date = start; date.isBefore(LocalDate.of(2026, 3, 31)); date = date.plusDays(1)) {
            records.add(TestData.cost(date, "project-a", "Compute Engine", 10));
        }
        records.add(TestData.cost(LocalDate.of(2026, 3, 31), "project-a", "Compute Engine", 1000));
        Dataset dataset = TestData.dataset(records, List.of(), start, LocalDate.of(2026, 3, 31));
        return new AnomalyService(dataset);
    }

    @Test
    void detectsASpikeAgainstTheTrailingMedian() {
        List<Anomaly> anomalies = serviceWithSpike().list(
                LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31), Set.of(), Set.of(), null);

        assertThat(anomalies).hasSize(1);
        Anomaly anomaly = anomalies.getFirst();
        assertThat(anomaly.date()).isEqualTo(LocalDate.of(2026, 3, 31));
        assertThat(anomaly.projectId()).isEqualTo("project-a");
        assertThat(anomaly.service()).isEqualTo("Compute Engine");
        assertThat(anomaly.expected()).isEqualTo(10.0);
        assertThat(anomaly.actual()).isEqualTo(1000.0);
        assertThat(anomaly.delta()).isEqualTo(990.0);
        assertThat(anomaly.deltaPct()).isEqualTo(9900.0);
        assertThat(anomaly.severity()).isEqualTo("medium");
        assertThat(anomaly.likelyCause()).contains("Autoscaler");
        assertThat(anomaly.id()).isEqualTo("project-a-compute-engine-2026-03-31");
    }

    @Test
    void filtersByRangeProjectEnvironmentAndSeverity() {
        AnomalyService service = serviceWithSpike();

        assertThat(service.count(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), Set.of(), Set.of()))
                .isEqualTo(1);
        assertThat(service.list(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 30), Set.of(), Set.of(), null))
                .isEmpty();
        assertThat(service.list(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31),
                Set.of("other-project"), Set.of(), null)).isEmpty();
        assertThat(service.list(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31),
                Set.of(), Set.of("staging"), null)).isEmpty();
        assertThat(service.list(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31),
                Set.of(), Set.of(), "low")).isEmpty();
        assertThat(service.list(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31),
                Set.of(), Set.of(), "MEDIUM")).hasSize(1);
    }

    @Test
    void ignoresFlatSpend() {
        List<CostRecord> records = new ArrayList<>();
        LocalDate start = LocalDate.of(2026, 2, 19);
        for (LocalDate date = start; !date.isAfter(LocalDate.of(2026, 3, 31)); date = date.plusDays(1)) {
            records.add(TestData.cost(date, "project-a", "BigQuery", 20));
        }
        Dataset dataset = TestData.dataset(records, List.of(), start, LocalDate.of(2026, 3, 31));
        AnomalyService service = new AnomalyService(dataset);

        assertThat(service.list(start, LocalDate.of(2026, 3, 31), Set.of(), Set.of(), null)).isEmpty();
    }

    @Test
    void classifiesHighSeverityForLargeDeltas() {
        List<CostRecord> records = new ArrayList<>();
        LocalDate start = LocalDate.of(2026, 2, 19);
        for (LocalDate date = start; date.isBefore(LocalDate.of(2026, 3, 31)); date = date.plusDays(1)) {
            records.add(TestData.cost(date, "project-a", "Compute Engine", 10));
        }
        records.add(TestData.cost(LocalDate.of(2026, 3, 31), "project-a", "Compute Engine", 5000));
        Dataset dataset = TestData.dataset(records, List.of(), start, LocalDate.of(2026, 3, 31));
        AnomalyService service = new AnomalyService(dataset);

        assertThat(service.list(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31), Set.of(), Set.of(), "high"))
                .hasSize(1);
    }
}
