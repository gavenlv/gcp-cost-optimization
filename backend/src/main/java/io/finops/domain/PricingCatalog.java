package io.finops.domain;

import java.util.List;

/**
 * Curated pricing reference for the services that dominate our bill.
 * Rates are indicative list prices in USD, excluding VAT and negotiated discounts.
 */
public record PricingCatalog(
        String currency,
        String asOf,
        String disclaimer,
        List<Region> regions,
        List<Model> models,
        List<ServicePricing> services
) {
    public record Region(String id, String name, String role, String description) {
    }

    public record Model(String id, String name, String summary, String bestFor, String caveat) {
    }

    public record ServicePricing(
            String service,
            String category,
            String billingModel,
            String commitment,
            List<Rate> rates,
            List<String> optimizations
    ) {
    }

    public record Rate(String sku, String unit, double euWest2, double euWest1, String notes) {
    }
}
