package io.finops.domain;

import java.time.LocalDate;

/**
 * A single normalised billing line item, equivalent to one row of a GCP billing
 * export (BigQuery Cloud Billing export) after label enrichment.
 */
public record CostRecord(
        LocalDate date,
        String projectId,
        String projectName,
        String environment,
        String usecase,
        String service,
        String sku,
        String region,
        String zone,
        String pricingModel,
        double usage,
        String unit,
        double unitPrice,
        double grossCost,
        double credits,
        double cost
) {
}
