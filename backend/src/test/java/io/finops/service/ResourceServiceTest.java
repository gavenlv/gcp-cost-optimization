package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Resource;
import io.finops.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceServiceTest {

    private ResourceService service;

    @BeforeEach
    void setUp() {
        List<Resource> resources = List.of(
                TestData.resource("vm-1", "VM", "ecom-prod-core", "production", 10.0, 100, 50, "idle-vm"),
                withStatus(TestData.resource("disk-1", "DISK", "ecom-staging", "staging", null, 40, 40, "unattached-disk"),
                        "UNATTACHED"),
                TestData.resource("sql-1", "CLOUD_SQL", "ecom-dev", "development", 5.0, 200, 60, "rightsize-database"),
                TestData.resource("bucket-1", "BUCKET", "ecom-prod-core", "production", null, 300, 100, "storage-lifecycle"),
                TestData.resource("ip-1", "STATIC_IP", "ecom-prod-core", "production", null, 18, 18, "unused-ip")
        );
        Dataset dataset = TestData.dataset(List.of(), resources,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28));
        service = new ResourceService(dataset);
    }

    @Test
    void listsEverythingSortedBySavingsAndSummarisesTheInventory() {
        ResourceService.Result result = service.list(null, null, null, null, null, 0, null);

        assertThat(result.items()).extracting(Resource::id)
                .containsExactly("bucket-1", "sql-1", "vm-1", "disk-1", "ip-1");
        assertThat(result.summary().total()).isEqualTo(5);
        assertThat(result.summary().idle()).isEqualTo(3);
        assertThat(result.summary().underutilised()).isEqualTo(2);
        assertThat(result.summary().withFindings()).isEqualTo(5);
        assertThat(result.summary().monthlyCost()).isEqualTo(658.0);
        assertThat(result.summary().potentialSavings()).isEqualTo(268.0);
    }

    @Test
    void filtersByEverySupportedDimension() {
        assertThat(service.list("VM", null, null, null, null, 0, null).items())
                .extracting(Resource::id).containsExactly("vm-1");
        assertThat(service.list("all", null, null, null, null, 0, null).items()).hasSize(5);
        assertThat(service.list(null, "ecom-prod-core", null, null, null, 0, null).items())
                .extracting(Resource::id).containsExactly("bucket-1", "vm-1", "ip-1");
        assertThat(service.list(null, null, "staging", null, null, 0, null).items())
                .extracting(Resource::id).containsExactly("disk-1");
        assertThat(service.list(null, null, null, "UNATTACHED", null, 0, null).items())
                .extracting(Resource::id).containsExactly("disk-1");
        assertThat(service.list(null, null, null, null, 5.0, 0, null).items())
                .extracting(Resource::id).containsExactly("sql-1");
        assertThat(service.list(null, null, null, null, null, 60, null).items())
                .extracting(Resource::id).containsExactly("bucket-1", "sql-1");
    }

    @Test
    void searchesNamesProjectsAndTypes() {
        assertThat(service.list(null, null, null, null, null, 0, "bucket").items())
                .extracting(Resource::id).containsExactly("bucket-1");
        assertThat(service.list(null, null, null, null, null, 0, "ecom-dev").items())
                .extracting(Resource::id).containsExactly("sql-1");
        assertThat(service.list(null, null, null, null, null, 0, "static").items())
                .extracting(Resource::id).containsExactly("ip-1");
        assertThat(service.list(null, null, null, null, null, 0, "missing").items()).isEmpty();
    }

    private static Resource withStatus(Resource resource, String status) {
        return new Resource(resource.id(), resource.name(), resource.type(), resource.projectId(),
                resource.projectName(), resource.environment(), resource.usecase(), resource.region(),
                resource.zone(), status, resource.cpuPct(), resource.memoryPct(), resource.diskUsedPct(),
                resource.lastActiveDays(), resource.monthlyCost(), resource.machineType(), resource.finding(),
                resource.recommendation(), resource.potentialSavings(), resource.ruleId());
    }
}
