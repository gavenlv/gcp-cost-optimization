package io.finops.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * An actionable optimisation opportunity produced by the rule engine.
 */
public record Recommendation(
        String id,
        String ruleId,
        String title,
        String description,
        String category,
        String service,
        String projectId,
        String projectName,
        String environment,
        String region,
        String resourceName,
        double monthlyCost,
        double monthlySavings,
        String effort,
        String risk,
        double confidence,
        String status,
        String action,
        List<Evidence> evidence,
        LocalDate detectedAt
) {
    public record Evidence(String label, String value) {
    }
}
