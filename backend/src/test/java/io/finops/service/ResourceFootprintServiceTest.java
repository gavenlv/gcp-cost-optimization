package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.ResourceFootprint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ResourceFootprintServiceTest {

    private Dataset dataset;
    private ResourceFootprintService service;

    @BeforeEach
    void setUp() {
        dataset = new Dataset();
        service = new ResourceFootprintService(dataset);
    }

    @Test
    void reportsASizeForAllFourServices() {
        ResourceFootprintService.Result result = service.footprint(Set.of(), Set.of(), Set.of());

        assertThat(result.summary().source()).isEqualTo("synthetic");
        assertThat(result.summary().asOf()).isEqualTo(Dataset.DATA_END);
        assertThat(result.summary().windowDays()).isEqualTo(ResourceFootprintService.WINDOW_DAYS);
        assertThat(result.summary().services()).isEqualTo(4);
        assertThat(result.summary().resources()).isPositive();
        assertThat(result.summary().totalSizeGb()).isPositive();
        assertThat(result.services()).extracting(ResourceFootprintService.ServiceFootprint::service)
                .containsExactlyInAnyOrder("Compute Engine", "Cloud Storage", "Cloud SQL", "Cloud Logging");

        assertThat(result.items()).isNotEmpty();
        assertThat(result.items()).allSatisfy(item -> {
            assertThat(item.projectId()).isNotBlank();
            assertThat(item.projectName()).isNotBlank();
            assertThat(item.environment()).isNotBlank();
            assertThat(item.sizeGb()).isGreaterThanOrEqualTo(0);
            assertThat(item.vCpu()).isGreaterThanOrEqualTo(0);
            assertThat(item.dailyIngestGb()).isGreaterThanOrEqualTo(0);
        });
    }

    @Test
    void joinsInventoryCountsAndBillingSizesForCompute() {
        ResourceFootprint footprint = item("Compute Engine", "ecom-prod-core");

        assertThat(footprint.resourceType()).isEqualTo("VM");
        assertThat(footprint.resourceCount())
                .isEqualTo(dataset.inventoryCount("ecom-prod-core", "VM"));
        assertThat(footprint.sizeGb()).isPositive();
        assertThat(footprint.vCpu()).isPositive();
        assertThat(footprint.region()).isEqualTo("eu-west2");
    }

    @Test
    void reportsBucketStorageAndLogIngest() {
        assertThat(item("Cloud Storage", "ecom-prod-core").sizeGb()).isPositive();
        assertThat(item("Cloud SQL", "ecom-prod-core").sizeGb()).isPositive();
        assertThat(item("Cloud Logging", "ecom-prod-core").sizeGb()).isPositive();
        assertThat(item("Cloud Logging", "ecom-prod-core").dailyIngestGb()).isPositive();
    }

    @Test
    void filtersByServiceProjectAndEnvironment() {
        ResourceFootprintService.Result serviceOnly =
                service.footprint(Set.of(), Set.of(), Set.of("cloud storage"));

        assertThat(serviceOnly.services()).extracting(ResourceFootprintService.ServiceFootprint::service)
                .containsExactly("Cloud Storage");
        assertThat(serviceOnly.items()).isNotEmpty()
                .allSatisfy(item -> assertThat(item.service()).isEqualTo("Cloud Storage"));

        ResourceFootprintService.Result projectOnly =
                service.footprint(Set.of("ecom-prod-core"), Set.of(), Set.of());
        assertThat(projectOnly.items()).isNotEmpty()
                .allSatisfy(item -> assertThat(item.projectId()).isEqualTo("ecom-prod-core"));

        ResourceFootprintService.Result stagingOnly =
                service.footprint(Set.of(), Set.of("staging"), Set.of());
        assertThat(stagingOnly.items()).isNotEmpty()
                .allSatisfy(item -> assertThat(item.environment()).isEqualTo("staging"));
    }

    @Test
    void sharesSumToAHundredPercent() {
        List<ResourceFootprintService.ServiceFootprint> services =
                service.footprint(Set.of(), Set.of(), Set.of()).services();

        double share = services.stream().mapToDouble(ResourceFootprintService.ServiceFootprint::sharePct).sum();
        assertThat(share).isCloseTo(100.0, within(0.5));
    }

    private ResourceFootprint item(String serviceName, String projectId) {
        return service.footprint(Set.of(), Set.of(), Set.of()).items().stream()
                .filter(item -> item.service().equals(serviceName) && item.projectId().equals(projectId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + serviceName + " for " + projectId));
    }
}
