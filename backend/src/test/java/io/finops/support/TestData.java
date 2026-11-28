package io.finops.support;

import io.finops.data.BillingSnapshot;
import io.finops.data.Dataset;
import io.finops.domain.CostRecord;
import io.finops.domain.Resource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small, readable fixtures shared by the unit and acceptance tests.
 */
public final class TestData {

    private TestData() {
    }

    public static CostRecord cost(LocalDate date, String projectId, String service, double net) {
        return cost(date, projectId, projectId, "production", "usecase", service,
                "eu-west2", "eu-west2-a", "on-demand", net);
    }

    public static CostRecord cost(LocalDate date, String projectId, String environment, String usecase,
                                  String service, String region, String zone, String model, double net) {
        return cost(date, projectId, projectId, environment, usecase, service, region, zone, model, net);
    }

    public static CostRecord cost(LocalDate date, String projectId, String projectName, String environment,
                                  String usecase, String service, String region, String zone,
                                  String model, double net) {
        return new CostRecord(
                date,
                projectId,
                projectName,
                environment,
                usecase,
                service,
                service + " sku",
                region,
                zone,
                model,
                10,
                "unit",
                net == 0 ? 0 : net / 10,
                net,
                0,
                net
        );
    }

    public static Resource resource(String id, String type, String projectId, String environment,
                                    Double cpuPct, double monthlyCost, double savings, String ruleId) {
        return new Resource(
                id,
                id,
                type,
                projectId,
                projectId + " name",
                environment,
                "usecase",
                "eu-west2",
                "",
                "RUNNING",
                cpuPct,
                null,
                null,
                null,
                monthlyCost,
                "n2-standard-4",
                "finding",
                "recommendation",
                savings,
                ruleId
        );
    }

    public static Dataset dataset(List<CostRecord> records, List<Resource> resources,
                                  LocalDate minDate, LocalDate maxDate) {
        Dataset dataset = new Dataset();
        Map<String, Dataset.ProjectInfo> projects = new LinkedHashMap<>();
        for (CostRecord record : records) {
            projects.putIfAbsent(record.projectId(), new Dataset.ProjectInfo(
                    record.projectId(),
                    record.projectName(),
                    record.environment(),
                    "owner",
                    "CC-1"
            ));
        }
        dataset.apply(new BillingSnapshot(
                List.copyOf(records),
                List.copyOf(resources),
                projects,
                minDate,
                maxDate,
                "test",
                Instant.now()
        ));
        return dataset;
    }
}
