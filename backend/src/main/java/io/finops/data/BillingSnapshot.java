package io.finops.data;

import io.finops.domain.CostRecord;
import io.finops.domain.Resource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Immutable view of one billing pull: normalised line items, the inventory
 * snapshot and the period they cover.
 */
public record BillingSnapshot(
        List<CostRecord> records,
        List<Resource> resources,
        Map<String, Dataset.ProjectInfo> projects,
        LocalDate minDate,
        LocalDate maxDate,
        String source,
        Instant capturedAt
) {
}
