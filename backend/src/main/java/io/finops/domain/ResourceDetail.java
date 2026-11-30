package io.finops.domain;

import java.util.Map;

/**
 * Inventory-level detail used by the resource footprint drill-down. Each row is
 * a single GCP resource with its location, configuration, size, run-rate cost and
 * labels so the footprint can be sliced by project, name, label or cost.
 */
public record ResourceDetail(
        String id,
        String name,
        String service,
        String resourceType,
        String projectId,
        String projectName,
        String environment,
        String usecase,
        String region,
        String zone,
        String status,
        String machineType,
        Double vCpu,
        Double memoryGb,
        Double sizeGb,
        Double dailyIngestGb,
        Integer retentionDays,
        Double accessPct,
        double monthlyCost,
        double potentialSavings,
        Map<String, String> labels
) {
}
