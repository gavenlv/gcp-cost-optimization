package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.ResourceDetail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceDetailServiceTest {

    private Dataset dataset;
    private ResourceDetailService service;

    @BeforeEach
    void setUp() {
        dataset = new Dataset();
        service = new ResourceDetailService(dataset);
    }

    @Test
    void exposesEveryFootprintService() {
        ResourceDetailService.Result result = service.details(Set.of(), Set.of(), null, null,
                List.of(), null, null, "size", "desc");

        assertThat(result.summary().resources()).isPositive();
        assertThat(result.summary().monthlyCost()).isPositive();
        assertThat(result.items()).extracting(ResourceDetail::service)
                .contains("Compute Engine", "Cloud Storage", "Cloud SQL", "Cloud Logging");
        assertThat(result.labels()).containsKeys("env", "usecase", "owner", "cost-center");
    }

    @Test
    void computesDetailRowsForComputeEngine() {
        ResourceDetailService.Result result = service.details(Set.of(), Set.of(), "Compute Engine",
                null, List.of(), null, null, "size", "desc");

        assertThat(result.items()).extracting(ResourceDetail::name)
                .contains("checkout-api-01", "pd-orphan-01", "snapshot-old-01");
        ResourceDetail vm = result.items().stream()
                .filter(item -> item.name().equals("checkout-api-01"))
                .findFirst().orElseThrow();
        assertThat(vm.resourceType()).isEqualTo("VM");
        assertThat(vm.vCpu()).isEqualTo(16);
        assertThat(vm.memoryGb()).isEqualTo(64);
        assertThat(vm.monthlyCost()).isEqualTo(545);
        assertThat(vm.labels()).containsEntry("env", "production")
                .containsEntry("machine-family", "n2-standard");
    }

    @Test
    void filtersByWildcardNameLabelAndCost() {
        ResourceDetailService.Result wildcard = service.details(Set.of(), Set.of(), "Compute Engine",
                "checkout-*", List.of(), null, null, "name", "asc");
        assertThat(wildcard.items()).extracting(ResourceDetail::name)
                .containsExactly("checkout-api-01", "checkout-api-02", "checkout-api-03");

        ResourceDetailService.Result label = service.details(Set.of(), Set.of(), null, null,
                List.of("env=production"), null, null, "name", "asc");
        assertThat(label.items()).isNotEmpty()
                .allSatisfy(item -> assertThat(item.labels()).containsEntry("env", "production"));

        ResourceDetailService.Result cheap = service.details(Set.of(), Set.of(), "Compute Engine",
                null, List.of(), null, 100.0, "cost", "desc");
        assertThat(cheap.items()).isNotEmpty()
                .allSatisfy(item -> assertThat(item.monthlyCost()).isLessThanOrEqualTo(100));
    }

    @Test
    void filtersByProjectAndSortsByCost() {
        ResourceDetailService.Result project = service.details(Set.of("ecom-prod-core"), Set.of(),
                "Compute Engine", null, List.of(), null, null, "cost", "desc");

        assertThat(project.items()).isNotEmpty()
                .allSatisfy(item -> assertThat(item.projectId()).isEqualTo("ecom-prod-core"));
        assertThat(project.items().get(0).monthlyCost())
                .isGreaterThanOrEqualTo(project.items().get(project.items().size() - 1).monthlyCost());
    }

    @Test
    void exposesStorageSqlAndLoggingAttributes() {
        ResourceDetail bucket = one("Cloud Storage", "gcs-media-prod");
        assertThat(bucket.sizeGb()).isEqualTo(22000);
        assertThat(bucket.accessPct()).isEqualTo(12);
        assertThat(bucket.labels()).containsEntry("storage-class", "standard");

        ResourceDetail sql = one("Cloud SQL", "sql-checkout-prod");
        assertThat(sql.vCpu()).isEqualTo(8);
        assertThat(sql.sizeGb()).isEqualTo(435);
        assertThat(sql.labels()).containsEntry("engine", "postgresql").containsEntry("ha", "true");

        ResourceDetail logs = one("Cloud Logging", "log-bucket-prod");
        assertThat(logs.retentionDays()).isEqualTo(30);
        assertThat(logs.dailyIngestGb()).isPositive();
        assertThat(logs.labels()).containsEntry("retention", "30d");
    }

    private ResourceDetail one(String serviceName, String name) {
        return service.details(Set.of(), Set.of(), serviceName, name, List.of(), null, null, "size", "desc")
                .items().stream()
                .filter(item -> item.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + name));
    }
}
