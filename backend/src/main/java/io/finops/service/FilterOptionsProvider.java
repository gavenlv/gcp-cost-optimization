package io.finops.service;

import io.finops.data.Dataset;
import io.finops.domain.CostRecord;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.TreeSet;

/**
 * Derives the filter metadata exposed by {@code /api/meta} from the current
 * billing snapshot. Kept separate from the aggregation engine so the latter
 * stays focused on calculations.
 */
@Component
public class FilterOptionsProvider {

    private final Dataset dataset;
    private final BudgetService budgetService;

    public FilterOptionsProvider(Dataset dataset, BudgetService budgetService) {
        this.dataset = dataset;
        this.budgetService = budgetService;
    }

    public AnalyticsService.FilterOptions build() {
        TreeSet<String> environments = new TreeSet<>();
        TreeSet<String> usecases = new TreeSet<>();
        TreeSet<String> services = new TreeSet<>();
        TreeSet<String> skus = new TreeSet<>();
        TreeSet<String> regions = new TreeSet<>();
        TreeSet<String> zones = new TreeSet<>();
        TreeSet<String> models = new TreeSet<>();
        boolean hasRegional = false;
        for (CostRecord r : dataset.records()) {
            environments.add(r.environment());
            usecases.add(r.usecase());
            services.add(r.service());
            skus.add(r.sku());
            regions.add(r.region());
            if (!r.zone().isBlank()) {
                zones.add(r.zone());
            } else {
                hasRegional = true;
            }
            models.add(r.pricingModel());
        }
        if (hasRegional) {
            zones.add("regional");
        }
        return new AnalyticsService.FilterOptions(
                "USD",
                dataset.minDate(),
                dataset.maxDate(),
                dataset.records().size(),
                List.copyOf(dataset.projects().values()),
                List.copyOf(environments),
                List.copyOf(usecases),
                List.copyOf(services),
                List.copyOf(skus),
                List.copyOf(regions),
                List.copyOf(zones),
                List.copyOf(models),
                List.of(
                        new AnalyticsService.DeploymentRegion("eu-west2", "London", "Primary"),
                        new AnalyticsService.DeploymentRegion("eu-west1", "Belgium", "DR / backup")
                ),
                budgetService.availableMonths()
        );
    }
}
