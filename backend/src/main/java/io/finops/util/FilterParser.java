package io.finops.util;

import io.finops.domain.CostFilter;
import org.springframework.util.MultiValueMap;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Parses repeated query parameters shared by all analytics endpoints.
 */
public final class FilterParser {

    private FilterParser() {
    }

    public static CostFilter parse(MultiValueMap<String, String> params, LocalDate defaultTo) {
        LocalDate from = date(params.getFirst("from"));
        LocalDate to = date(params.getFirst("to"));
        if (to == null) {
            to = defaultTo;
        }
        if (from == null) {
            from = to.minusDays(29);
        }
        if (from.isAfter(to)) {
            LocalDate swap = from;
            from = to;
            to = swap;
        }
        return new CostFilter(
                from,
                to,
                set(params.get("project")),
                set(params.get("env")),
                set(params.get("usecase")),
                set(params.get("service")),
                set(params.get("sku")),
                set(params.get("region")),
                set(params.get("zone")),
                set(params.get("pricingModel")),
                params.getFirst("q")
        );
    }

    public static List<String> list(MultiValueMap<String, String> params, String key) {
        List<String> values = params.get(key);
        return values == null ? List.of() : values;
    }

    private static Set<String> set(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                result.add(value);
            }
        }
        return result;
    }

    private static LocalDate date(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
