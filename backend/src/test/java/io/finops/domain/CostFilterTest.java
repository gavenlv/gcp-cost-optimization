package io.finops.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CostFilterTest {

    private static final CostRecord RECORD = new CostRecord(
            LocalDate.of(2026, 11, 10),
            "ecom-prod-core",
            "Commerce Core Platform",
            "production",
            "checkout",
            "Compute Engine",
            "N2 Instance Core",
            "eu-west2",
            "eu-west2-a",
            "on-demand",
            12,
            "vCPU-hour",
            0.0381,
            120,
            0,
            120
    );

    @Test
    void emptyFilterMatchesEverything() {
        assertThat(CostFilter.empty().matches(RECORD)).isTrue();
    }

    @Test
    void rejectsDatesOutsideTheRange() {
        assertThat(CostFilter.empty().withRange(LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 30))
                .matches(RECORD)).isFalse();
        assertThat(CostFilter.empty().withRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 9))
                .matches(RECORD)).isFalse();
        assertThat(CostFilter.empty().withRange(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 10))
                .matches(RECORD)).isTrue();
    }

    @Test
    void rejectsMismatchedDimensions() {
        assertThat(filter(Set.of("other"), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of("staging"), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of("catalogue"), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of("BigQuery"), Set.of(), Set.of(), Set.of(), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of("Other SKU"), Set.of(), Set.of(), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of("eu-west1"), Set.of(), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of("eu-west2-b"), Set.of(), null)
                .matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of("spot"), null)
                .matches(RECORD)).isFalse();
    }

    @Test
    void acceptsMatchingDimensions() {
        assertThat(filter(Set.of("ecom-prod-core"), Set.of("production"), Set.of("checkout"), Set.of("Compute Engine"),
                Set.of("N2 Instance Core"), Set.of("eu-west2"), Set.of("eu-west2-a"), Set.of("on-demand"), "core")
                .matches(RECORD)).isTrue();
    }

    @Test
    void treatsBlankZonesAsRegionalWhenSelected() {
        CostRecord regional = new CostRecord(LocalDate.of(2026, 11, 10), "p", "P", "production", "u",
                "Cloud SQL", "s", "eu-west2", "", "on-demand", 1, "hour", 1, 1, 0, 1);
        CostFilter filter = filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                Set.of("regional"), Set.of(), null);
        assertThat(filter.matches(regional)).isTrue();
    }

    @Test
    void freeTextSearchMatchesAnyDimensionCaseInsensitively() {
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                "COMMERCE").matches(RECORD)).isTrue();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                "eu-west").matches(RECORD)).isTrue();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                "n2 instance").matches(RECORD)).isTrue();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                "unmatched").matches(RECORD)).isFalse();
        assertThat(filter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                "   ").matches(RECORD)).isTrue();
    }

    private static CostFilter filter(Set<String> projects, Set<String> environments, Set<String> usecases,
                                     Set<String> services, Set<String> skus, Set<String> regions,
                                     Set<String> zones, Set<String> models, String q) {
        return new CostFilter(null, null, projects, environments, usecases, services, skus, regions, zones, models, q);
    }
}
