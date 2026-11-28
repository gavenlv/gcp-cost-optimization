package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.Resource;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Resource inventory queries used by the idle and under-utilisation views.
 */
@Service
public class ResourceService {

    private static final Set<String> IDLE_RULES =
            Set.of("idle-vm", "scheduling", "unattached-disk", "unused-lb", "unused-ip");
    private static final Set<String> UNDERUTILISED_RULES =
            Set.of("rightsize-vm", "rightsize-memory", "rightsize-cache", "rightsize-database",
                    "kubernetes-rightsize", "oversized-disk", "dr-standby", "orchestration",
                    "rightsize-endpoint", "storage-lifecycle", "log-retention");

    private final Dataset dataset;

    public ResourceService(Dataset dataset) {
        this.dataset = dataset;
    }

    public record Summary(int total, int idle, int underutilised, int withFindings,
                          double monthlyCost, double potentialSavings) {
    }

    public record Result(Summary summary, List<Resource> items) {
    }

    public Result list(String type, String project, String environment, String status,
                       Double maxCpu, double minSavings, String q) {
        List<Resource> items = dataset.resources().stream()
                .filter(r -> type == null || type.isBlank() || "all".equalsIgnoreCase(type) || r.type().equalsIgnoreCase(type))
                .filter(r -> project == null || project.isBlank() || r.projectId().equals(project))
                .filter(r -> environment == null || environment.isBlank() || r.environment().equals(environment))
                .filter(r -> status == null || status.isBlank() || "all".equalsIgnoreCase(status) || r.status().equalsIgnoreCase(status))
                .filter(r -> maxCpu == null || (r.cpuPct() != null && r.cpuPct() <= maxCpu))
                .filter(r -> r.potentialSavings() >= minSavings)
                .filter(r -> q == null || q.isBlank()
                        || r.name().toLowerCase().contains(q.toLowerCase())
                        || r.projectName().toLowerCase().contains(q.toLowerCase())
                        || r.type().toLowerCase().contains(q.toLowerCase()))
                .sorted(Comparator.comparingDouble(Resource::potentialSavings).reversed())
                .toList();

        Summary summary = new Summary(
                items.size(),
                (int) items.stream().filter(r -> IDLE_RULES.contains(r.ruleId())).count(),
                (int) items.stream().filter(r -> UNDERUTILISED_RULES.contains(r.ruleId())).count(),
                (int) items.stream().filter(r -> r.potentialSavings() >= 1).count(),
                round(items.stream().mapToDouble(Resource::monthlyCost).sum()),
                round(items.stream().mapToDouble(Resource::potentialSavings).sum())
        );
        return new Result(summary, items);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
