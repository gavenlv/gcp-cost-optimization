package io.finops.domain;

/**
 * Utilisation of one GKE node over the scan window, including the reason the
 * remaining capacity is idle.
 *
 * <p>{@code cpuUtilPct} and {@code memoryUtilPct} are measured against
 * allocatable capacity. {@code requestPct} is the share of allocatable capacity
 * reserved by pod requests, which explains the difference between "no pods" and
 * "pods reserved but idle".</p>
 */
public record GkeNodeUsage(
        String id,
        String name,
        String cluster,
        String nodePool,
        String projectId,
        String projectName,
        String environment,
        String zone,
        String machineType,
        int pods,
        double allocatableCpuCores,
        double allocatableMemoryGb,
        double cpuCores,
        double memoryGb,
        double cpuRequestCores,
        double memoryRequestGb,
        double cpuUtilPct,
        double memoryUtilPct,
        double requestPct,
        double monthlyCost,
        double wastedMonthlyCost,
        String idleReason,
        String idleDetail,
        String recommendation
) {
}
