package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Recommendation;
import io.finops.domain.Resource;
import io.finops.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecommendationServiceTest {

    private RecommendationService service;

    @BeforeEach
    void setUp() {
        List<Resource> resources = List.of(
                TestData.resource("idle-1", "VM", "ecom-prod-core", "production", 2.0, 500, 100, "idle-vm"),
                TestData.resource("sql-1", "CLOUD_SQL", "ecom-staging", "staging", 10.0, 300, 50, "nonprod-ha")
        );
        Dataset dataset = TestData.dataset(List.of(), resources,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28));
        service = new RecommendationService(new RecommendationCatalogueFactory(dataset));
    }

    @Test
    void buildsTheCatalogueFromResourcesPlusCuratedBacklog() {
        List<Recommendation> all = service.all();

        assertThat(all).hasSize(8);
        assertThat(all).extracting(Recommendation::id)
                .contains("rec-idle-1", "rec-sql-1", "rec-commit-prod-core-compute", "rec-commit-prod-sql",
                        "rec-bq-editions", "rec-dr-replication", "rec-cdn-origin", "rec-commit-gke");
        Recommendation idle = all.stream().filter(r -> r.id().equals("rec-idle-1")).findFirst().orElseThrow();
        assertThat(idle.title()).isEqualTo("Stop idle instance idle-1");
        assertThat(idle.category()).isEqualTo("Idle resources");
        assertThat(idle.service()).isEqualTo("Compute Engine");
        assertThat(idle.evidence()).isNotEmpty();
        assertThat(idle.monthlySavings()).isEqualTo(100.0);
        assertThat(idle.status()).isEqualTo("open");
    }

    @Test
    void filtersByStatusCategoryProjectEnvironmentServiceAndSavings() {
        assertThat(service.list("open", null, null, null, null, 0, null)).hasSize(8);
        assertThat(service.list("dismissed", null, null, null, null, 0, null)).isEmpty();
        assertThat(service.list("all", null, null, null, null, 0, null)).hasSize(8);

        assertThat(service.list(null, "Idle resources", null, null, null, 0, null))
                .extracting(Recommendation::id).containsExactly("rec-idle-1");
        assertThat(service.list(null, "Databases", null, null, null, 0, null))
                .extracting(Recommendation::id).containsExactly("rec-sql-1");
        assertThat(service.list(null, null, "ecom-prod-core", null, null, 0, null))
                .hasSize(4);
        assertThat(service.list(null, null, null, "staging", null, 0, null))
                .extracting(Recommendation::id).containsExactly("rec-sql-1");
        assertThat(service.list(null, null, null, null, "Cloud SQL", 0, null))
                .extracting(Recommendation::id).containsExactlyInAnyOrder("rec-commit-prod-sql", "rec-sql-1");
        assertThat(service.list(null, null, null, null, null, 1000, null))
                .extracting(Recommendation::id).containsExactlyInAnyOrder("rec-bq-editions", "rec-cdn-origin");
    }

    @Test
    void sortsBySavingsConfidenceRecencyAndEffort() {
        assertThat(service.list(null, null, null, null, null, 0, "savings").getFirst().id())
                .isEqualTo("rec-cdn-origin");
        assertThat(service.list(null, null, null, null, null, 0, null).getFirst().id())
                .isEqualTo("rec-cdn-origin");
        assertThat(service.list(null, null, null, null, null, 0, "confidence").getFirst().id())
                .isEqualTo("rec-idle-1");

        List<Recommendation> recent = service.list(null, null, null, null, null, 0, "recent");
        assertThat(recent.getFirst().id()).isEqualTo("rec-idle-1");
        assertThat(recent.get(1).id()).isEqualTo("rec-sql-1");

        List<Recommendation> byEffort = service.list(null, null, null, null, null, 0, "effort");
        assertThat(byEffort.getFirst().effort()).isEqualTo("low");
        assertThat(byEffort.getLast().effort()).isEqualTo("medium");
    }

    @Test
    void summarisesSavingsAndStatusCounts() {
        RecommendationService.Summary summary = service.summary();

        assertThat(summary.total()).isEqualTo(8);
        assertThat(summary.openCount()).isEqualTo(8);
        assertThat(summary.acceptedCount()).isZero();
        assertThat(summary.dismissedCount()).isZero();
        assertThat(summary.implementedCount()).isZero();
        assertThat(summary.openMonthlySavings()).isEqualTo(5405.0);
        assertThat(summary.annualizedOpenSavings()).isEqualTo(64860.0);
        assertThat(summary.byCategory())
                .extracting(RecommendationService.CategoryBreakdown::category)
                .contains("Idle resources", "Commitments", "Networking");
    }

    @Test
    void updatesStatusAndKeepsTheCatalogueImmutable() {
        Recommendation updated = service.updateStatus("rec-idle-1", "ACCEPTED").orElseThrow();
        assertThat(updated.status()).isEqualTo("accepted");
        assertThat(service.all().stream().filter(r -> r.id().equals("rec-idle-1")).findFirst().orElseThrow()
                .status()).isEqualTo("accepted");

        RecommendationService.Summary summary = service.summary();
        assertThat(summary.openCount()).isEqualTo(7);
        assertThat(summary.acceptedCount()).isEqualTo(1);
        assertThat(summary.acceptedMonthlySavings()).isEqualTo(100.0);
        assertThat(summary.openMonthlySavings()).isEqualTo(5305.0);
        assertThat(service.openSavings(Set.of(), Set.of())).isEqualTo(5305.0);
    }

    @Test
    void rejectsUnknownStatusesAndMissingIds() {
        assertThatThrownBy(() -> service.updateStatus("rec-idle-1", "archived"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported status");
        assertThatThrownBy(() -> service.updateStatus("rec-idle-1", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.updateStatus("does-not-exist", "accepted")).isEmpty();
    }

    @Test
    void scopesTopAndOpenAggregatesToProjectAndEnvironment() {
        assertThat(service.openCount(Set.of(), Set.of())).isEqualTo(8);
        assertThat(service.openCount(Set.of("ecom-prod-core"), Set.of())).isEqualTo(4);
        assertThat(service.openCount(Set.of(), Set.of("staging"))).isEqualTo(1);
        assertThat(service.top(Set.of("ecom-prod-core"), Set.of(), 2))
                .hasSize(2)
                .allMatch(r -> r.projectId().equals("ecom-prod-core"));
        assertThat(service.top(Set.of(), Set.of(), 100)).hasSize(8);
    }
}
