package io.finops.domain;

/**
 * One project-level resource footprint row for a single GCP service.
 *
 * <p>Storage sizes are expressed in GB. Compute Engine reports provisioned disk
 * capacity in {@code sizeGb} and capacity in {@code vCpu}. Cloud Logging reports
 * retained log storage in {@code sizeGb} and average daily ingest in
 * {@code dailyIngestGb}. The values are derived from the usage quantities of the
 * Cloud Billing export over a trailing window, which is how GCP reports the
 * footprint of these resources.</p>
 */
public record ResourceFootprint(
        String service,
        String resourceType,
        String projectId,
        String projectName,
        String environment,
        String region,
        int resourceCount,
        double sizeGb,
        double vCpu,
        double dailyIngestGb
) {
}
