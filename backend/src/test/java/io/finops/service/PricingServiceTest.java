package io.finops.service;

import io.finops.domain.PricingCatalog;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PricingServiceTest {

    private final PricingService service = new PricingService();

    @Test
    void exposesEurCatalogueWithBothDeploymentRegions() {
        PricingCatalog catalog = service.catalog();

        assertThat(catalog.currency()).isEqualTo("USD");
        assertThat(catalog.asOf()).isEqualTo("2026-11-01");
        assertThat(catalog.disclaimer()).isNotBlank();
        assertThat(catalog.regions())
                .extracting(PricingCatalog.Region::id)
                .containsExactly("eu-west2", "eu-west1", "EU", "global");
        assertThat(catalog.regions().getFirst().role()).isEqualTo("Primary");
        assertThat(catalog.regions().get(1).role()).isEqualTo("DR / backup");
    }

    @Test
    void listsEveryPricingModelUsedByBilling() {
        assertThat(service.catalog().models())
                .extracting(PricingCatalog.Model::id)
                .containsExactly("on-demand", "sustained", "commit-1y", "commit-3y", "spot", "autopilot", "edition");
    }

    @Test
    void containsPricedServicesWithLondonAndBelgiumRates() {
        PricingCatalog catalog = service.catalog();

        assertThat(catalog.services()).hasSizeGreaterThanOrEqualTo(20);
        PricingCatalog.ServicePricing compute = catalog.services().stream()
                .filter(s -> s.service().equals("Compute Engine"))
                .findFirst()
                .orElseThrow();
        assertThat(compute.rates()).isNotEmpty();
        assertThat(compute.optimizations()).isNotEmpty();
        PricingCatalog.Rate n2 = compute.rates().stream()
                .filter(r -> r.sku().equals("N2 vCPU"))
                .findFirst()
                .orElseThrow();
        assertThat(n2.euWest2()).isGreaterThan(n2.euWest1());
        assertThat(n2.unit()).isEqualTo("vCPU-hour");
    }

    @Test
    void everyServiceHasRatesAndGuidance() {
        for (PricingCatalog.ServicePricing pricing : service.catalog().services()) {
            assertThat(pricing.rates()).as(pricing.service()).isNotEmpty();
            assertThat(pricing.optimizations()).as(pricing.service()).isNotEmpty();
            assertThat(pricing.billingModel()).as(pricing.service()).isNotBlank();
            assertThat(pricing.commitment()).as(pricing.service()).isNotBlank();
        }
    }
}
