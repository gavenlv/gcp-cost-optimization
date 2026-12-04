package io.finops.gke;

/**
 * Turns utilisation numbers into the finding text, idle reason taxonomy and the
 * recommended action shown in the UI. Shared by the synthetic warehouse and the
 * Cloud Monitoring collector so both data sources explain waste identically.
 */
public final class GkeFindings {

    public record Finding(String status, String finding, String recommendation) {
    }

    public record IdleReason(String code, String detail, String recommendation) {
    }

    private GkeFindings() {
    }

    public static Finding pod(double cpuUtilPct, double memoryUtilPct, double cpuRequestCores) {
        double peak = Math.max(cpuUtilPct, memoryUtilPct);
        if (cpuRequestCores <= 0) {
            return new Finding("RUNNING", null, null);
        }
        if (cpuUtilPct < 5 && memoryUtilPct < 10) {
            return new Finding(
                    "IDLE",
                    "Idle — using " + Math.round(cpuUtilPct) + "% of requested CPU over the scan window",
                    "Scale the deployment to zero outside business hours or delete it if the workload moved"
            );
        }
        if (peak < 25) {
            double ratio = peak <= 0 ? 0 : Math.round(100 / peak);
            return new Finding(
                    "RUNNING",
                    "Requests are about " + (ratio <= 1 ? "1" : String.valueOf(ratio)) + "× the observed peak",
                    "Lower CPU and memory requests to the p95 so the scheduler can pack pods onto fewer nodes"
            );
        }
        return new Finding("RUNNING", null, null);
    }

    public static IdleReason node(NodePricing.Machine machine,
                                 int pods,
                                 double cpuUtilPct,
                                 double memoryUtilPct,
                                 double requestPct,
                                 String environment) {
        double util = Math.max(cpuUtilPct, memoryUtilPct);
        boolean nonProduction = environment != null && !"production".equalsIgnoreCase(environment);

        if (machine.gpus() > 0 && util < 35) {
            return new IdleReason(
                    "gpu-bound",
                    "CPU and memory sit at " + Math.round(util) + "% because the GPU is the bottleneck",
                    "Check GPU duty cycle; if the GPU is also idle, move training to Spot or scale the pool to zero between jobs"
            );
        }
        if (pods == 0) {
            return new IdleReason(
                    "empty-node",
                    "No pods scheduled — the node is billed but carries no workload",
                    nonProduction
                            ? "Scale the non-production pool to zero outside working hours and let the autoscaler add nodes on demand"
                            : "Enable cluster autoscaler scale-down and check that node affinity or taints are not blocking scheduling"
            );
        }
        if (requestPct >= 55 && util < 15) {
            return new IdleReason(
                    "requested-not-used",
                    "Pods reserve " + Math.round(requestPct) + "% of allocatable capacity but use " + Math.round(util) + "%",
                    "Reduce pod requests to the observed p95 to release reserved capacity and allow denser bin-packing"
            );
        }
        if (util < 12) {
            return new IdleReason(
                    "low-utilisation",
                    "Node utilisation is " + Math.round(util) + "% of allocatable capacity",
                    nonProduction
                            ? "Schedule scale-to-zero for this pool outside business hours"
                            : "Move the workload to a smaller machine family or consolidate it onto a shared pool"
            );
        }
        if (util < 35) {
            return new IdleReason(
                    "fragmented",
                    "Free capacity is spread thin, so no additional pod fits without adding a node",
                    "Enable autopilot/bin-packing or add a smaller node type so free fragments can be used"
            );
        }
        return new IdleReason("healthy", null, null);
    }
}
