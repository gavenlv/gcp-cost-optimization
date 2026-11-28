package io.finops.domain;

import java.time.LocalDate;
import java.util.Set;

/**
 * Immutable filter set shared by every analytics endpoint.
 */
public record CostFilter(
        LocalDate from,
        LocalDate to,
        Set<String> projects,
        Set<String> environments,
        Set<String> usecases,
        Set<String> services,
        Set<String> skus,
        Set<String> regions,
        Set<String> zones,
        Set<String> pricingModels,
        String q
) {

    public static CostFilter empty() {
        return new CostFilter(null, null, Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null);
    }

    public CostFilter withRange(LocalDate newFrom, LocalDate newTo) {
        return new CostFilter(newFrom, newTo, projects, environments, usecases, services, skus, regions, zones, pricingModels, q);
    }

    public boolean matches(CostRecord r) {
        if (from != null && r.date().isBefore(from)) {
            return false;
        }
        if (to != null && r.date().isAfter(to)) {
            return false;
        }
        if (!projects.isEmpty() && !projects.contains(r.projectId())) {
            return false;
        }
        if (!environments.isEmpty() && !environments.contains(r.environment())) {
            return false;
        }
        if (!usecases.isEmpty() && !usecases.contains(r.usecase())) {
            return false;
        }
        if (!services.isEmpty() && !services.contains(r.service())) {
            return false;
        }
        if (!skus.isEmpty() && !skus.contains(r.sku())) {
            return false;
        }
        if (!regions.isEmpty() && !regions.contains(r.region())) {
            return false;
        }
        if (!zones.isEmpty() && !zones.contains(r.zone())
                && !(r.zone().isBlank() && zones.contains("regional"))) {
            return false;
        }
        if (!pricingModels.isEmpty() && !pricingModels.contains(r.pricingModel())) {
            return false;
        }
        if (q != null && !q.isBlank()) {
            String needle = q.toLowerCase();
            return r.projectId().toLowerCase().contains(needle)
                    || r.projectName().toLowerCase().contains(needle)
                    || r.usecase().toLowerCase().contains(needle)
                    || r.service().toLowerCase().contains(needle)
                    || r.sku().toLowerCase().contains(needle)
                    || r.zone().toLowerCase().contains(needle)
                    || r.region().toLowerCase().contains(needle);
        }
        return true;
    }
}
