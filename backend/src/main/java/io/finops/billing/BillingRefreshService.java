package io.finops.billing;

import io.finops.data.BillingSnapshot;
import io.finops.data.Dataset;
import io.finops.service.AnalyticsService;
import io.finops.service.AnomalyService;
import io.finops.service.BudgetService;
import io.finops.service.RecommendationService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Keeps the in-memory billing warehouse fresh.
 *
 * <p>On startup the warehouse already holds the deterministic synthetic dataset.
 * When {@code finops.billing.source=bigquery} the loader replaces it with the
 * aggregated Cloud Billing export and keeps pulling at a fixed interval. A failed
 * pull leaves the previous snapshot in place so the charts never go blank.</p>
 */
@Service
public class BillingRefreshService {

    private static final Logger log = LoggerFactory.getLogger(BillingRefreshService.class);

    private final Dataset dataset;
    private final BigQueryBillingLoader loader;
    private final BillingProperties properties;
    private final BudgetService budgetService;
    private final AnomalyService anomalyService;
    private final RecommendationService recommendationService;
    private final AnalyticsService analyticsService;

    private final Object monitor = new Object();
    private final AtomicReference<Status> status = new AtomicReference<>();

    public BillingRefreshService(Dataset dataset,
                                 BigQueryBillingLoader loader,
                                 BillingProperties properties,
                                 BudgetService budgetService,
                                 AnomalyService anomalyService,
                                 RecommendationService recommendationService,
                                 AnalyticsService analyticsService) {
        this.dataset = dataset;
        this.loader = loader;
        this.properties = properties;
        this.budgetService = budgetService;
        this.anomalyService = anomalyService;
        this.recommendationService = recommendationService;
        this.analyticsService = analyticsService;
    }

    public record Status(
            String source,
            String configuredSource,
            boolean enabled,
            Instant lastRefreshed,
            Instant lastAttempt,
            long lineItems,
            String lastError,
            long durationMs,
            long refreshIntervalSeconds
    ) {
    }

    @PostConstruct
    void initialize() {
        Instant now = Instant.now();
        status.set(new Status(
                dataset.source(),
                properties.getSource(),
                loader.enabled(),
                now,
                now,
                dataset.records().size(),
                null,
                0,
                properties.getRefreshIntervalSeconds()
        ));
        if (loader.enabled()) {
            // Do not block startup on credential discovery or a slow BigQuery job:
            // serve the current snapshot immediately and swap it when the pull lands.
            Thread.ofVirtual().name("billing-initial-refresh").start(this::refresh);
        }
    }

    /**
     * Pulls a snapshot now. Safe to call from the API: concurrent callers are
     * serialised and a failure keeps the previous data.
     */
    public Status refresh() {
        synchronized (monitor) {
            Instant attempt = Instant.now();
            long started = System.nanoTime();
            Status previous = status.get();

            if (!loader.enabled()) {
                Status synthetic = new Status(
                        dataset.source(),
                        properties.getSource(),
                        false,
                        previous == null ? attempt : previous.lastRefreshed(),
                        attempt,
                        dataset.records().size(),
                        null,
                        0,
                        properties.getRefreshIntervalSeconds()
                );
                status.set(synthetic);
                return synthetic;
            }

            try {
                BillingSnapshot snapshot = loader.load();
                apply(snapshot);
                long duration = (System.nanoTime() - started) / 1_000_000;
                Status next = new Status(
                        snapshot.source(),
                        properties.getSource(),
                        true,
                        snapshot.capturedAt(),
                        attempt,
                        snapshot.records().size(),
                        null,
                        duration,
                        properties.getRefreshIntervalSeconds()
                );
                status.set(next);
                return next;
            } catch (RuntimeException ex) {
                long duration = (System.nanoTime() - started) / 1_000_000;
                log.error("BigQuery billing refresh failed; keeping the previous snapshot: {}", ex.getMessage(), ex);
                Status failed = new Status(
                        dataset.source(),
                        properties.getSource(),
                        true,
                        previous == null ? null : previous.lastRefreshed(),
                        attempt,
                        dataset.records().size(),
                        ex.getMessage(),
                        duration,
                        properties.getRefreshIntervalSeconds()
                );
                status.set(failed);
                return failed;
            }
        }
    }

    private void apply(BillingSnapshot snapshot) {
        dataset.apply(snapshot);
        budgetService.rebuild();
        anomalyService.rebuild();
        recommendationService.rebuild();
        analyticsService.refresh();
    }

    /** Fires every {@code finops.billing.refresh-interval-seconds}; no-op for synthetic data. */
    @Scheduled(
            fixedDelayString = "${finops.billing.refresh-interval-seconds:300}000",
            initialDelayString = "${finops.billing.refresh-interval-seconds:300}000"
    )
    public void scheduledRefresh() {
        if (loader.enabled()) {
            refresh();
        }
    }

    public Status status() {
        Status current = status.get();
        if (current == null) {
            return new Status(dataset.source(), properties.getSource(), loader.enabled(),
                    null, null, dataset.records().size(), null, 0, properties.getRefreshIntervalSeconds());
        }
        return current;
    }
}
