package io.finops.gke;

import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converts raw pod and node measurements into the domain rows used by the API:
 * utilisation percentages, cost attribution, waste and idle reasoning.
 *
 * <p>The same maths is applied to synthetic data and to the Cloud Monitoring
 * pull, so a number shown for a synthetic cluster means the same thing as for a
 * real one.</p>
 */
public final class GkeUsageCalculator {

    private GkeUsageCalculator() {
    }

    /** One pod's average usage over the scan window. */
    public record PodSample(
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
            double memoryRequestGb
    ) {
    }

    /** One node's allocatable capacity. */
    public record NodeSample(
            String name,
            String cluster,
            String nodePool,
            String projectId,
            String projectName,
            String environment,
            String zone,
            String machineType,
            double allocatableCpuCores,
            double allocatableMemoryGb,
            double monthlyCost
    ) {
    }

    public record Result(List<GkePodUsage> pods, List<GkeNodeUsage> nodes) {
    }

    private record NodeAggregate(NodeSample sample,
                                 NodePricing.Machine machine,
                                 double monthlyCost,
                                 int pods,
                                 double cpuCores,
                                 double memoryGb,
                                 double cpuRequestCores,
                                 double memoryRequestGb) {
    }

    public static Result build(List<PodSample> pods, List<NodeSample> nodes, GkeProperties.Pricing pricing) {
        Map<String, List<PodSample>> podsByNode = new LinkedHashMap<>();
        for (PodSample pod : pods) {
            podsByNode.computeIfAbsent(nodeKey(pod.cluster(), pod.node()), key -> new ArrayList<>()).add(pod);
        }

        Map<String, NodeAggregate> aggregates = new LinkedHashMap<>();
        for (NodeSample node : nodes) {
            aggregates.put(nodeKey(node.cluster(), node.name()), aggregate(node, podsByNode, pricing));
        }
        // A pod can reference a node that the node metric query did not return
        // (for example a node that just joined). Add an implicit sample so the
        // pod still contributes to the totals.
        for (Map.Entry<String, List<PodSample>> entry : podsByNode.entrySet()) {
            if (aggregates.containsKey(entry.getKey())) {
                continue;
            }
            PodSample first = entry.getValue().getFirst();
            double requestedCores = entry.getValue().stream().mapToDouble(PodSample::cpuRequestCores).sum();
            double requestedMemory = entry.getValue().stream().mapToDouble(PodSample::memoryRequestGb).sum();
            double usedCores = entry.getValue().stream().mapToDouble(PodSample::cpuCores).sum();
            double usedMemory = entry.getValue().stream().mapToDouble(PodSample::memoryGb).sum();
            NodeSample implicit = new NodeSample(
                    first.node(),
                    first.cluster(),
                    first.nodePool(),
                    first.projectId(),
                    first.projectName(),
                    first.environment(),
                    "",
                    "",
                    Math.max(requestedCores / 0.7, usedCores),
                    Math.max(requestedMemory / 0.7, usedMemory),
                    0
            );
            aggregates.put(entry.getKey(), aggregate(implicit, podsByNode, pricing));
        }

        List<GkePodUsage> podRows = new ArrayList<>();
        for (PodSample pod : pods) {
            NodeAggregate node = aggregates.get(nodeKey(pod.cluster(), pod.node()));
            podRows.add(podRow(pod, node));
        }
        podRows.sort(Comparator.comparingDouble(GkePodUsage::wastedMonthlyCost).reversed()
                .thenComparing(Comparator.comparingDouble(GkePodUsage::monthlyCost).reversed())
                .thenComparing(GkePodUsage::name));

        List<GkeNodeUsage> nodeRows = new ArrayList<>();
        for (NodeAggregate aggregate : aggregates.values()) {
            nodeRows.add(nodeRow(aggregate, pricing));
        }
        nodeRows.sort(Comparator.comparingDouble(GkeNodeUsage::wastedMonthlyCost).reversed()
                .thenComparing(GkeNodeUsage::name));

        return new Result(List.copyOf(podRows), List.copyOf(nodeRows));
    }

    private static NodeAggregate aggregate(NodeSample sample,
                                           Map<String, List<PodSample>> podsByNode,
                                           GkeProperties.Pricing pricing) {
        double allocatableCores = Math.max(sample.allocatableCpuCores(), 0.001);
        double allocatableMemory = Math.max(sample.allocatableMemoryGb(), 0.001);
        NodePricing.Machine machine = NodePricing.parse(sample.machineType(), allocatableCores, allocatableMemory);
        double monthlyCost = sample.monthlyCost() > 0
                ? sample.monthlyCost()
                : NodePricing.monthlyCost(machine, pricing);
        List<PodSample> hosted = podsByNode.getOrDefault(nodeKey(sample.cluster(), sample.name()), List.of());
        return new NodeAggregate(
                sample,
                machine,
                monthlyCost,
                hosted.size(),
                hosted.stream().mapToDouble(PodSample::cpuCores).sum(),
                hosted.stream().mapToDouble(PodSample::memoryGb).sum(),
                hosted.stream().mapToDouble(PodSample::cpuRequestCores).sum(),
                hosted.stream().mapToDouble(PodSample::memoryRequestGb).sum()
        );
    }

    private static GkePodUsage podRow(PodSample pod, NodeAggregate node) {
        double allocCores = node == null ? 0 : Math.max(node.sample().allocatableCpuCores(), 0.001);
        double allocMemory = node == null ? 0 : Math.max(node.sample().allocatableMemoryGb(), 0.001);
        double nodeCost = node == null ? 0 : node.monthlyCost();

        double cpuUtil;
        double memoryUtil;
        double reservedShare;
        if (pod.cpuRequestCores() > 0) {
            cpuUtil = pod.cpuCores() / pod.cpuRequestCores() * 100;
            reservedShare = Math.max(pod.cpuRequestCores() / allocCores, pod.memoryRequestGb() / allocMemory);
        } else {
            cpuUtil = allocCores > 0 ? pod.cpuCores() / allocCores * 100 : 0;
            reservedShare = Math.max(pod.cpuCores() / allocCores, pod.memoryGb() / allocMemory);
        }
        if (pod.memoryRequestGb() > 0) {
            memoryUtil = pod.memoryGb() / pod.memoryRequestGb() * 100;
        } else {
            memoryUtil = allocMemory > 0 ? pod.memoryGb() / allocMemory * 100 : 0;
        }

        double monthlyCost = nodeCost * Math.min(1, Math.max(0, reservedShare));
        double efficiency = Math.min(1, Math.max(0, Math.max(cpuUtil, memoryUtil) / 100));
        double wasted = monthlyCost * (1 - efficiency);

        GkeFindings.Finding finding = GkeFindings.pod(cpuUtil, memoryUtil, pod.cpuRequestCores());
        return new GkePodUsage(
                slug(pod.cluster() + "-" + pod.namespace() + "-" + pod.name()),
                pod.name(),
                pod.namespace(),
                pod.cluster(),
                pod.node(),
                pod.nodePool(),
                pod.projectId(),
                pod.projectName(),
                pod.environment(),
                pod.usecase(),
                pod.workload(),
                pod.containers(),
                NodePricing.round(pod.cpuCores(), 3),
                NodePricing.round(pod.memoryGb(), 2),
                NodePricing.round(pod.cpuRequestCores(), 3),
                NodePricing.round(pod.memoryRequestGb(), 2),
                NodePricing.round(cpuUtil, 1),
                NodePricing.round(memoryUtil, 1),
                NodePricing.round(monthlyCost, 2),
                NodePricing.round(wasted, 2),
                finding.status(),
                finding.finding(),
                finding.recommendation()
        );
    }

    private static GkeNodeUsage nodeRow(NodeAggregate aggregate, GkeProperties.Pricing pricing) {
        NodeSample sample = aggregate.sample();
        double allocCores = Math.max(sample.allocatableCpuCores(), 0.001);
        double allocMemory = Math.max(sample.allocatableMemoryGb(), 0.001);
        double cpuUtil = aggregate.cpuCores() / allocCores * 100;
        double memoryUtil = aggregate.memoryGb() / allocMemory * 100;
        double requestPct = Math.max(
                aggregate.cpuRequestCores() / allocCores,
                aggregate.memoryRequestGb() / allocMemory) * 100;
        double efficiency = Math.min(1, Math.max(0, Math.max(cpuUtil, memoryUtil) / 100));
        // The GPU premium is not wasted capacity when CPU is idle because the GPU
        // is the bottleneck, so only the CPU/memory share is written off.
        double reclaimable = aggregate.monthlyCost()
                - aggregate.machine().gpus() * pricing.getGpuMonthly();
        double wasted = Math.max(0, reclaimable) * (1 - efficiency);

        GkeFindings.IdleReason reason = GkeFindings.node(
                aggregate.machine(), aggregate.pods(), cpuUtil, memoryUtil, requestPct, sample.environment());

        return new GkeNodeUsage(
                slug(sample.cluster() + "-" + sample.name()),
                sample.name(),
                sample.cluster(),
                sample.nodePool(),
                sample.projectId(),
                sample.projectName(),
                sample.environment(),
                sample.zone(),
                aggregate.machine().type(),
                aggregate.pods(),
                NodePricing.round(allocCores, 2),
                NodePricing.round(allocMemory, 1),
                NodePricing.round(aggregate.cpuCores(), 2),
                NodePricing.round(aggregate.memoryGb(), 2),
                NodePricing.round(aggregate.cpuRequestCores(), 2),
                NodePricing.round(aggregate.memoryRequestGb(), 2),
                NodePricing.round(cpuUtil, 1),
                NodePricing.round(memoryUtil, 1),
                NodePricing.round(requestPct, 1),
                NodePricing.round(aggregate.monthlyCost(), 2),
                NodePricing.round(wasted, 2),
                reason.code(),
                reason.detail(),
                reason.recommendation()
        );
    }

    private static String nodeKey(String cluster, String node) {
        return (cluster == null ? "" : cluster) + "|" + (node == null ? "" : node);
    }

    static String slug(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
    }
}
