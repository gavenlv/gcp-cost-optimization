package io.finops.gke;

import io.finops.domain.GkeNodeUsage;
import io.finops.domain.GkePodUsage;

import java.time.Instant;
import java.util.List;

/**
 * Result of one GKE telemetry scan: pod usage, node utilisation and the window
 * the averages cover.
 */
public record GkeSnapshot(
        List<GkePodUsage> pods,
        List<GkeNodeUsage> nodes,
        Instant capturedAt,
        String source,
        int windowMinutes
) {
}
