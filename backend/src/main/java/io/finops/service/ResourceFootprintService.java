package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.CostRecord;
import io.finops.domain.ResourceFootprint;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Builds a resource footprint by service from the current GCP snapshot.
 *
 * <p>The pull reuses the Cloud Billing quantities already fetched by
 * {@code BigQueryBillingLoader}: its usage column carries the resource size for
 * storage SKUs ({@code GB-month}), the provisioned vCPU for compute SKUs
 * ({@code vCPU-hour}) and the ingested volume for logging SKUs ({@code GiB}).
 * Resource counts are joined from the inventory snapshot. This works for both the
 * bundled synthetic warehouse and the live BigQuery pull.</p>
 */
@Service
public class ResourceFootprintService {

    static final int WINDOW_DAYS = 30;

    private static final List<ServiceSpec> SERVICES = List.of(
            new ServiceSpec("Compute Engine", "VM", "VM"),
            new ServiceSpec("Cloud Storage", "BUCKET", "BUCKET"),
            new ServiceSpec("Cloud SQL", "CLOUD_SQL", "CLOUD_SQL"),
            new ServiceSpec("Cloud Logging", "LOGGING_BUCKET", "LOGGING_BUCKET")
    );

    private final Dataset dataset;

    public ResourceFootprintService(Dataset dataset) {
        this.dataset = dataset;
    }

    private record ServiceSpec(String service, String resourceType, String inventoryType) {
    }

    public record Summary(
            String source,
            LocalDate asOf,
            int windowDays,
            int services,
            long resources,
            double totalSizeGb,
            double totalVCpu,
            double totalDailyIngestGb
    ) {
    }

    public record ServiceFootprint(
            String service,
            String resourceType,
            int resources,
            double sizeGb,
            double sharePct,
            double vCpu,
            double dailyIngestGb,
            int projects
    ) {
    }

    public record Result(
            Summary summary,
            List<ServiceFootprint> services,
            List<ResourceFootprint> items
    ) {
    }

    public Result footprint(Collection<String> projects, Collection<String> environments, Collection<String> services) {
        Set<String> projectFilter = normalise(projects);
        Set<String> environmentFilter = normalise(environments);
        Set<String> serviceFilter = normalise(services);
        LocalDate asOf = dataset.maxDate();
        LocalDate from = asOf.minusDays(WINDOW_DAYS - 1L);

        Map<String, Accumulator> accumulators = new LinkedHashMap<>();

        // Seed with inventory counts so a project appears even when it has no
        // billable usage for a given service (for example a stopped VM fleet).
        for (Dataset.ProjectInfo project : dataset.projects().values()) {
            if (!matches(projectFilter, project.id()) || !matches(environmentFilter, project.environment())) {
                continue;
            }
            for (ServiceSpec spec : SERVICES) {
                if (!matchesService(serviceFilter, spec)) {
                    continue;
                }
                int count = dataset.inventoryCount(project.id(), spec.inventoryType());
                if (count > 0) {
                    Accumulator accumulator = accumulator(accumulators, project.id(), spec,
                            project.name(), project.environment());
                    accumulator.resourceCount = count;
                }
            }
        }

        for (CostRecord record : dataset.records()) {
            if (record.date().isBefore(from) || record.date().isAfter(asOf)) {
                continue;
            }
            ServiceSpec spec = specFor(record.service());
            if (spec == null
                    || !matches(projectFilter, record.projectId())
                    || !matches(environmentFilter, record.environment())
                    || !matchesService(serviceFilter, spec)) {
                continue;
            }
            Accumulator accumulator = accumulator(accumulators, record.projectId(), spec,
                    record.projectName(), record.environment());
            accumulator.add(record);
        }

        for (Accumulator accumulator : accumulators.values()) {
            if (accumulator.resourceCount == 0) {
                accumulator.resourceCount = dataset.inventoryCount(
                        accumulator.projectId, accumulator.spec.inventoryType());
            }
        }

        List<ResourceFootprint> items = accumulators.values().stream()
                .filter(Accumulator::hasData)
                .map(Accumulator::toFootprint)
                .sorted(Comparator.comparingDouble(ResourceFootprint::sizeGb).reversed()
                        .thenComparing(ResourceFootprint::service)
                        .thenComparing(ResourceFootprint::projectId))
                .toList();

        double totalSizeGb = items.stream().mapToDouble(ResourceFootprint::sizeGb).sum();
        double totalVCpu = items.stream().mapToDouble(ResourceFootprint::vCpu).sum();
        double totalDailyIngestGb = items.stream().mapToDouble(ResourceFootprint::dailyIngestGb).sum();

        List<ServiceFootprint> serviceRows = new ArrayList<>();
        for (ServiceSpec spec : SERVICES) {
            if (!matchesService(serviceFilter, spec)) {
                continue;
            }
            List<ResourceFootprint> group = items.stream()
                    .filter(item -> item.service().equals(spec.service()))
                    .toList();
            double sizeGb = group.stream().mapToDouble(ResourceFootprint::sizeGb).sum();
            double vCpu = group.stream().mapToDouble(ResourceFootprint::vCpu).sum();
            double ingestGb = group.stream().mapToDouble(ResourceFootprint::dailyIngestGb).sum();
            serviceRows.add(new ServiceFootprint(
                    spec.service(),
                    spec.resourceType(),
                    group.stream().mapToInt(ResourceFootprint::resourceCount).sum(),
                    round(sizeGb, 2),
                    totalSizeGb > 0 ? round(sizeGb / totalSizeGb * 100, 1) : 0,
                    round(vCpu, 1),
                    round(ingestGb, 1),
                    group.size()
            ));
        }
        serviceRows.sort(Comparator.comparingDouble(ServiceFootprint::sizeGb).reversed()
                .thenComparing(ServiceFootprint::service));

        Summary summary = new Summary(
                dataset.source(),
                asOf,
                WINDOW_DAYS,
                serviceRows.size(),
                items.stream().mapToInt(ResourceFootprint::resourceCount).sum(),
                round(totalSizeGb, 2),
                round(totalVCpu, 1),
                round(totalDailyIngestGb, 1)
        );
        return new Result(summary, List.copyOf(serviceRows), items);
    }

    private static Accumulator accumulator(Map<String, Accumulator> accumulators, String projectId,
                                           ServiceSpec spec, String projectName, String environment) {
        return accumulators.computeIfAbsent(projectId + "|" + spec.service(),
                key -> new Accumulator(projectId, spec, projectName, environment));
    }

    private static ServiceSpec specFor(String service) {
        if (service == null) {
            return null;
        }
        for (ServiceSpec spec : SERVICES) {
            if (spec.service().equalsIgnoreCase(service)) {
                return spec;
            }
        }
        return null;
    }

    private static Set<String> normalise(Collection<String> values) {
        if (values == null) {
            return Set.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank() && !"all".equalsIgnoreCase(value))
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean matches(Set<String> filter, String value) {
        return filter.isEmpty() || (value != null && filter.contains(value.toLowerCase(Locale.ROOT)));
    }

    private static boolean matchesService(Set<String> filter, ServiceSpec spec) {
        return filter.isEmpty() || filter.contains(spec.service().toLowerCase(Locale.ROOT));
    }

    private static String normalisedUnit(CostRecord record) {
        return record.unit() == null ? "" : record.unit().trim().toLowerCase(Locale.ROOT);
    }

    /** Normalises a billing usage row to the capacity it represents in GB per day. */
    private static double capacityGb(CostRecord record) {
        String unit = normalisedUnit(record);
        return switch (unit) {
            // GCP bills storage in GB-month: one day of usage is capacity / 30.
            case "gb-month", "gigabyte month", "gibibyte month", "gb-mo" -> record.usage() * 30;
            // The detailed export commonly reports storage in byte-seconds.
            case "byte-seconds", "byte-second" -> record.usage() / 86_400.0 / 1_000_000_000.0;
            case "gibibyte-seconds", "gibibyte-second" -> record.usage() / 86_400.0 / 1_073_741_824.0;
            default -> 0;
        };
    }

    /** Normalises a billing usage row to vCPU-hours for the day. */
    private static double vCpuHours(CostRecord record) {
        String unit = normalisedUnit(record);
        return switch (unit) {
            case "vcpu-hour", "vcpu-hours", "core-hour", "core-hours" -> record.usage();
            case "vcpu-second", "vcpu-seconds", "core-second", "core-seconds", "seconds", "second" ->
                    record.usage() / 3_600.0;
            default -> 0;
        };
    }

    /** Normalises a billing usage row to GiB ingested for the day. */
    private static double ingestGib(CostRecord record) {
        String unit = normalisedUnit(record);
        return switch (unit) {
            case "gib", "gibibyte", "gibibytes" -> record.usage();
            case "gb", "gigabyte", "gigabytes" -> record.usage() * 1_000_000_000.0 / 1_073_741_824.0;
            case "bytes", "byte" -> record.usage() / 1_073_741_824.0;
            default -> 0;
        };
    }

    private static double round(double value, int places) {
        double factor = Math.pow(10, places);
        return Math.round(value * factor) / factor;
    }

    private static final class Accumulator {
        final String projectId;
        final ServiceSpec spec;
        final String projectName;
        final String environment;
        final Map<String, Integer> regions = new LinkedHashMap<>();
        /** Per-day totals: [0] capacity GB, [1] vCPU-hours, [2] ingested GiB. */
        final Map<LocalDate, double[]> daily = new TreeMap<>();
        int resourceCount;

        Accumulator(String projectId, ServiceSpec spec, String projectName, String environment) {
            this.projectId = projectId;
            this.spec = spec;
            this.projectName = projectName == null || projectName.isBlank() ? projectId : projectName;
            this.environment = environment == null || environment.isBlank() ? "unknown" : environment;
        }

        void add(CostRecord record) {
            if (record.region() != null && !record.region().isBlank()) {
                regions.merge(record.region(), 1, Integer::sum);
            }
            double[] totals = daily.computeIfAbsent(record.date(), date -> new double[3]);
            switch (spec.service()) {
                case "Compute Engine" -> {
                    totals[0] += capacityGb(record);
                    totals[1] += vCpuHours(record);
                }
                case "Cloud Storage", "Cloud SQL" -> totals[0] += capacityGb(record);
                case "Cloud Logging" -> {
                    totals[0] += capacityGb(record);
                    totals[2] += ingestGib(record);
                }
                default -> {
                }
            }
        }

        boolean hasData() {
            return resourceCount > 0 || daily.values().stream()
                    .anyMatch(values -> values[0] > 0 || values[1] > 0 || values[2] > 0);
        }

        ResourceFootprint toFootprint() {
            // The median day removes weekend dips and one-off billing spikes. Each
            // daily value has already been normalised to a capacity quantity.
            return new ResourceFootprint(
                    spec.service(),
                    spec.resourceType(),
                    projectId,
                    projectName,
                    environment,
                    dominantRegion(),
                    resourceCount,
                    round(median(0), 2),
                    round(median(1) / 24, 1),
                    round(median(2), 1)
            );
        }

        private double median(int index) {
            if (daily.isEmpty()) {
                return 0;
            }
            double[] values = daily.values().stream()
                    .mapToDouble(totals -> totals[index])
                    .sorted()
                    .toArray();
            int middle = values.length / 2;
            return values.length % 2 == 1
                    ? values[middle]
                    : (values[middle - 1] + values[middle]) / 2.0;
        }

        private String dominantRegion() {
            return regions.entrySet().stream()
                    .max(Map.Entry.<String, Integer>comparingByValue()
                            .thenComparing(Map.Entry.comparingByKey()))
                    .map(Map.Entry::getKey)
                    .orElse("");
        }
    }
}
