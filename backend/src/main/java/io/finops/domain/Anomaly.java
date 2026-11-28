package io.finops.domain;

import java.time.LocalDate;

/**
 * A statistically significant daily cost deviation for a project + service pair.
 */
public record Anomaly(
        String id,
        LocalDate date,
        String projectId,
        String projectName,
        String environment,
        String service,
        double expected,
        double actual,
        double delta,
        double deltaPct,
        String severity,
        String likelyCause
) {
}
