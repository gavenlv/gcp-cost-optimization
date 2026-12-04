package io.finops.gke;

import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GkeUsageCalculatorTest {

    private final GkeProperties.Pricing pricing = new GkeProperties.Pricing();

    @Test
    void attributesPodCostFromReservedNodeCapacity() {
        GkeUsageCalculator.NodeSample node = new GkeUsageCalculator.NodeSample(
                "node-a", "gke-test", "core-pool", "proj", "Project", "production", "eu-west2-a",
                "n2-standard-8", 7.52, 28.8, 0);
        GkeUsageCalculator.PodSample pod = new GkeUsageCalculator.PodSample(
                "checkout-api-7d9c4-0", "checkout", "gke-test", "node-a", "core-pool",
                "proj", "Project", "production", "checkout", "checkout-api", 2,
                0.1, 0.4, 1.0, 2.0);

        GkeUsageCalculator.Result result = GkeUsageCalculator.build(List.of(pod), List.of(node), pricing);

        GkePodUsage row = result.pods().getFirst();
        assertThat(row.cpuUtilPct()).isCloseTo(10.0, within(0.1));
        assertThat(row.memoryUtilPct()).isCloseTo(20.0, within(0.1));
        assertThat(row.monthlyCost()).isPositive();
        assertThat(row.wastedMonthlyCost()).isGreaterThan(0);
        assertThat(row.finding()).isNotNull();
        assertThat(row.status()).isEqualTo("RUNNING");
    }

    @Test
    void marksNodeWithoutPodsAsEmpty() {
        GkeUsageCalculator.NodeSample node = new GkeUsageCalculator.NodeSample(
                "node-b", "gke-staging", "staging-pool", "proj", "Project", "staging", "eu-west2-b",
                "e2-standard-4", 3.76, 14.4, 0);

        GkeUsageCalculator.Result result = GkeUsageCalculator.build(List.of(), List.of(node), pricing);

        GkeNodeUsage row = result.nodes().getFirst();
        assertThat(row.idleReason()).isEqualTo("empty-node");
        assertThat(row.pods()).isZero();
        assertThat(row.monthlyCost()).isPositive();
        assertThat(row.wastedMonthlyCost()).isEqualTo(row.monthlyCost());
        assertThat(row.recommendation()).containsIgnoringCase("scale");
    }

    @Test
    void explainsIdleGpuNodesAsGpuBound() {
        GkeUsageCalculator.NodeSample node = new GkeUsageCalculator.NodeSample(
                "node-c", "gke-ml", "ml-pool", "proj", "Project", "production", "eu-west2-c",
                "a2-highgpu-1g", 11.28, 76.5, 0);
        GkeUsageCalculator.PodSample pod = new GkeUsageCalculator.PodSample(
                "training-abc12-0", "recommendations", "gke-ml", "node-c", "ml-pool",
                "proj", "Project", "production", "recommendations", "training", 1,
                0.5, 4.0, 4.0, 16.0);

        GkeUsageCalculator.Result result = GkeUsageCalculator.build(List.of(pod), List.of(node), pricing);

        GkeNodeUsage row = result.nodes().getFirst();
        assertThat(row.idleReason()).isEqualTo("gpu-bound");
        assertThat(row.machineType()).isEqualTo("a2-highgpu-1g");
        assertThat(row.monthlyCost()).isGreaterThan(1000);
    }

    @Test
    void detectsReservedButUnusedRequests() {
        GkeUsageCalculator.NodeSample node = new GkeUsageCalculator.NodeSample(
                "node-d", "gke-prod", "core-pool", "proj", "Project", "production", "eu-west2-a",
                "n2-standard-8", 7.52, 28.8, 0);
        GkeUsageCalculator.PodSample pod = new GkeUsageCalculator.PodSample(
                "cart-api-abc12-0", "cart", "gke-prod", "node-d", "core-pool",
                "proj", "Project", "production", "cart", "cart-api", 1,
                0.1, 0.2, 5.0, 16.0);

        GkeUsageCalculator.Result result = GkeUsageCalculator.build(List.of(pod), List.of(node), pricing);

        assertThat(result.nodes().getFirst().idleReason()).isEqualTo("requested-not-used");
        assertThat(result.pods().getFirst().status()).isEqualTo("IDLE");
    }

    @Test
    void infersMachineTypeWhenMonitoringDoesNotReportIt() {
        assertThat(NodePricing.inferMachineType(7.52, 28.8)).isEqualTo("n2-standard-8");
        assertThat(NodePricing.inferMachineType(3.76, 28.0)).isEqualTo("n2-highmem-4");

        NodePricing.Machine machine = NodePricing.parse("", 7.52, 28.8);
        assertThat(machine.type()).isEqualTo("n2-standard-8");
        assertThat(NodePricing.monthlyCost(machine, pricing)).isPositive();
    }
}
