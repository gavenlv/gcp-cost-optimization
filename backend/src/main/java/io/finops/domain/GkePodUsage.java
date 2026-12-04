package io.finops.domain;

/**
 * Average resource usage of one Kubernetes pod over the scan window.
 *
 * <p>CPU is expressed in cores and memory in GB so it can be compared with the
 * pod's requests and with node allocatable capacity without unit conversion in
 * the UI.</p>
 */
public record GkePodUsage(
        String id,
        String name,
        String namespace,
        String cluster,
        String node,
        String nodePool,
        String projectId,
        String projectName,
        String environment,
        String usecase,
        String workload,
        int containers,
        double cpuCores,
        double memoryGb,
        double cpuRequestCores,
        double memoryRequestGb,
        double cpuUtilPct,
        double memoryUtilPct,
        double monthlyCost,
        double wastedMonthlyCost,
        String status,
        String finding,
        String recommendation
) {
}
