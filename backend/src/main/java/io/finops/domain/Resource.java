package io.finops.domain;

/**
 * Inventory item used for utilisation analysis and rightsizing decisions.
 */
public record Resource(
        String id,
        String name,
        String type,
        String projectId,
        String projectName,
        String environment,
        String usecase,
        String region,
        String zone,
        String status,
        Double cpuPct,
        Double memoryPct,
        Double diskUsedPct,
        Integer lastActiveDays,
        double monthlyCost,
        String machineType,
        String finding,
        String recommendation,
        double potentialSavings,
        String ruleId
) {
}
