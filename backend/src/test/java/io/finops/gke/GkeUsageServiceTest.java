package io.finops.gke;

import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GkeUsageServiceTest {

    private GkeUsageService service;

    @BeforeEach
    void setUp() {
        GkeProperties properties = new GkeProperties();
        properties.setScanIntervalSeconds(3600);
        properties.setWindowMinutes(60);
        service = new GkeUsageService(properties, new MonitoringGkeLoader(properties),
                new GkeSyntheticWarehouse(properties));
        service.initialize();
    }

    private static GkeUsageService.GkeQuery query(Set<String> projects, Set<String> environments,
                                                  Set<String> usecases, Set<String> clusters,
                                                  String dimension, String sort, String direction) {
        return new GkeUsageService.GkeQuery(projects, environments, usecases, clusters, Set.of(),
                dimension, sort, direction, "");
    }

    @Test
    void scansEveryPodAndNodeInTheSyntheticCluster() {
        GkeUsageService.Overview overview = service.overview(query(Set.of(), Set.of(), Set.of(), Set.of(),
                "usecase", "waste", "desc"));

        GkeUsageService.Summary summary = overview.summary();
        assertThat(summary.source()).isEqualTo("synthetic");
        assertThat(summary.windowMinutes()).isEqualTo(60);
        assertThat(summary.scanIntervalSeconds()).isEqualTo(3600);
        assertThat(summary.pods()).isGreaterThan(20);
        assertThat(summary.nodes()).isGreaterThan(15);
        assertThat(summary.clusters()).isGreaterThanOrEqualTo(5);
        assertThat(summary.monthlyNodeCost()).isPositive();
        assertThat(summary.wastedMonthlyCost()).isPositive();
        assertThat(summary.wastedMonthlyCost()).isLessThan(summary.monthlyNodeCost());
        assertThat(summary.avgCpuUtilPct()).isBetween(0.0, 100.0);
        assertThat(summary.idlePods()).isPositive();
        assertThat(summary.topWasteUsecase()).isNotBlank();
        assertThat(summary.capturedAt()).isBefore(Instant.now().plusSeconds(5));
    }

    @Test
    void groupsTopDownByUsecaseAndDrillsIntoEnvironment() {
        GkeUsageService.Overview byUsecase = service.overview(query(Set.of(), Set.of(), Set.of(), Set.of(),
                "usecase", "waste", "desc"));

        assertThat(byUsecase.dimension()).isEqualTo("usecase");
        assertThat(byUsecase.groups()).extracting(GkeUsageService.Group::key)
                .contains("checkout", "cart", "warm-standby", "feature-dev");
        assertThat(byUsecase.groups().getFirst().wastedMonthlyCost())
                .isGreaterThanOrEqualTo(byUsecase.groups().getLast().wastedMonthlyCost());

        GkeUsageService.Group cart = byUsecase.groups().stream()
                .filter(group -> "cart".equals(group.key()))
                .findFirst()
                .orElseThrow();
        assertThat(cart.idlePods()).isPositive();
        assertThat(cart.pods()).isEqualTo(2);

        GkeUsageService.Overview byEnvironment = service.overview(query(Set.of(), Set.of(), Set.of(), Set.of(),
                "environment", "waste", "desc"));
        assertThat(byEnvironment.groups()).extracting(GkeUsageService.Group::key)
                .contains("production", "staging", "development", "test");
    }

    @Test
    void drillsIntoThePodsOfOneUsecase() {
        GkeUsageService.PodsResult pods = service.pods(query(Set.of(), Set.of(), Set.of("cart"), Set.of(),
                "usecase", "waste", "desc"));

        assertThat(pods.total()).isEqualTo(2);
        assertThat(pods.items()).allSatisfy(pod -> {
            assertThat(pod.usecase()).isEqualTo("cart");
            assertThat(pod.environment()).isEqualTo("production");
            assertThat(pod.cluster()).isNotBlank();
            assertThat(pod.node()).isNotBlank();
        });
        assertThat(pods.items()).anySatisfy(pod -> assertThat(pod.status()).isEqualTo("IDLE"));
    }

    @Test
    void explainsWhyNodeCapacityIsIdle() {
        GkeUsageService.NodesResult nodes = service.nodes(query(Set.of(), Set.of(), Set.of(), Set.of(),
                "usecase", "waste", "desc"));

        assertThat(nodes.total()).isGreaterThan(15);
        assertThat(nodes.idleNodes()).isPositive();
        assertThat(nodes.emptyNodes()).isPositive();
        assertThat(nodes.wastedMonthlyCost()).isPositive();
        assertThat(nodes.items()).allSatisfy(node -> {
            assertThat(node.idleReason()).isNotBlank();
            assertThat(node.allocatableCpuCores()).isPositive();
            assertThat(node.monthlyCost()).isPositive();
            assertThat(node.wastedMonthlyCost()).isLessThanOrEqualTo(node.monthlyCost());
        });
        assertThat(nodes.items()).anySatisfy(node -> assertThat(node.idleReason()).isEqualTo("empty-node"));
        assertThat(nodes.items()).anySatisfy(node -> assertThat(node.idleReason()).isEqualTo("gpu-bound"));
    }

    @Test
    void filtersPodsAndNodesByProject() {
        GkeUsageService.Overview overview = service.overview(query(Set.of("ecom-dev"), Set.of(), Set.of(), Set.of(),
                "usecase", "waste", "desc"));

        assertThat(overview.summary().pods()).isEqualTo(4);
        assertThat(overview.groups()).allSatisfy(group ->
                assertThat(group.environment()).isEqualTo("development"));

        GkeUsageService.NodesResult nodes = service.nodes(query(Set.of("ecom-dev"), Set.of(), Set.of(), Set.of(),
                "usecase", "waste", "desc"));
        assertThat(nodes.total()).isEqualTo(2);
        assertThat(nodes.items()).allSatisfy(node -> assertThat(node.projectId()).isEqualTo("ecom-dev"));
    }

    @Test
    void refreshRepublishesTheSnapshotAndStatus() {
        GkeUsageService.Status before = service.status();
        GkeUsageService.Status after = service.refresh();

        assertThat(after.lastAttempt()).isAfterOrEqualTo(before.lastAttempt());
        assertThat(after.pods()).isEqualTo(before.pods());
        assertThat(after.nodes()).isEqualTo(before.nodes());
        assertThat(after.lastError()).isNull();
        assertThat(after.enabled()).isFalse();
    }

    @Test
    void reportsTheWorstUsecaseFirstWhenSortingByWaste() {
        GkeUsageService.Overview overview = service.overview(query(Set.of(), Set.of(), Set.of(), Set.of(),
                "usecase", "waste", "desc"));
        List<GkeUsageService.Group> groups = overview.groups();

        double top = groups.getFirst().wastedMonthlyCost();
        double total = groups.stream().mapToDouble(GkeUsageService.Group::wastedMonthlyCost).sum();
        assertThat(top).isGreaterThan(0);
        assertThat(top).isLessThanOrEqualTo(total);
        assertThat(groups.stream().map(GkeUsageService.Group::key).distinct().count())
                .isEqualTo(groups.size());
        assertThat(groups).extracting(GkeUsageService.Group::pods)
                .allSatisfy(pods -> assertThat(pods).isPositive());
        assertThat(groups.getFirst().cpuUtilPct()).isGreaterThanOrEqualTo(0);
        assertThat(groups).extracting(GkeUsageService.Group::monthlyCost)
                .allSatisfy(cost -> assertThat(cost).isGreaterThanOrEqualTo(0.0));
        assertThat(service.pods(query(Set.of(), Set.of(), Set.of(), Set.of(), "usecase", "name", "asc"))
                .items()).extracting(GkePodUsage::name).isSorted();
    }
}
