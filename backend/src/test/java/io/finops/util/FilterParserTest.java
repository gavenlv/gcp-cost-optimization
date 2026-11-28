package io.finops.util;

import io.finops.domain.CostFilter;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FilterParserTest {

    private static final LocalDate DEFAULT_TO = LocalDate.of(2026, 11, 28);

    @Test
    void appliesDefaultThirtyDayWindowWhenNoDatesProvided() {
        CostFilter filter = FilterParser.parse(new LinkedMultiValueMap<>(), DEFAULT_TO);

        assertThat(filter.to()).isEqualTo(DEFAULT_TO);
        assertThat(filter.from()).isEqualTo(DEFAULT_TO.minusDays(29));
        assertThat(filter.projects()).isEmpty();
        assertThat(filter.q()).isNull();
    }

    @Test
    void parsesRepeatedParametersIntoLinkedSets() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("project", "ecom-prod-core");
        params.add("project", "ecom-dr");
        params.add("env", "production");
        params.add("service", "Compute Engine");
        params.add("sku", "N2");
        params.add("region", "eu-west2");
        params.add("zone", "eu-west2-a");
        params.add("pricingModel", "on-demand");
        params.add("usecase", "checkout");
        params.add("q", "  checkout ");

        CostFilter filter = FilterParser.parse(params, DEFAULT_TO);

        assertThat(filter.projects()).containsExactly("ecom-prod-core", "ecom-dr");
        assertThat(filter.environments()).containsExactly("production");
        assertThat(filter.services()).containsExactly("Compute Engine");
        assertThat(filter.skus()).containsExactly("N2");
        assertThat(filter.regions()).containsExactly("eu-west2");
        assertThat(filter.zones()).containsExactly("eu-west2-a");
        assertThat(filter.pricingModels()).containsExactly("on-demand");
        assertThat(filter.usecases()).containsExactly("checkout");
        assertThat(filter.q()).isEqualTo("  checkout ");
    }

    @Test
    void skipsBlankDimensionValues() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("project", " ");
        params.add("project", "");
        params.add("project", "ecom-dev");

        assertThat(FilterParser.parse(params, DEFAULT_TO).projects()).containsExactly("ecom-dev");
    }

    @Test
    void ignoresUnparseableDatesAndFallsBackToDefaults() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("from", "not-a-date");
        params.add("to", "2026-11-10");

        CostFilter filter = FilterParser.parse(params, DEFAULT_TO);

        assertThat(filter.to()).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(filter.from()).isEqualTo(LocalDate.of(2026, 10, 12));
    }

    @Test
    void swapsInvertedRanges() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("from", "2026-11-20");
        params.add("to", "2026-11-01");

        CostFilter filter = FilterParser.parse(params, DEFAULT_TO);

        assertThat(filter.from()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(filter.to()).isEqualTo(LocalDate.of(2026, 11, 20));
    }

    @Test
    void listReturnsEmptyForMissingKey() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        assertThat(FilterParser.list(params, "project")).isEmpty();

        params.add("project", "a");
        assertThat(FilterParser.list(params, "project")).containsExactly("a");
    }
}
