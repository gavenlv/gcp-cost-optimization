package io.finops.domain;

/**
 * Monthly budget envelope with burn-rate projection.
 */
public record Budget(
        String month,
        String projectId,
        String projectName,
        String environment,
        double budget,
        double actual,
        double forecast,
        double utilizationPct,
        String status
) {
}
