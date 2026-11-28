package io.finops.billing;

import com.google.cloud.bigquery.BigQuery;
import com.google.cloud.bigquery.BigQueryOptions;
import com.google.cloud.bigquery.FieldValue;
import com.google.cloud.bigquery.FieldValueList;
import com.google.cloud.bigquery.QueryJobConfiguration;
import com.google.cloud.bigquery.QueryParameterValue;
import com.google.cloud.bigquery.TableResult;
import io.finops.data.BillingSnapshot;
import io.finops.data.Dataset;
import io.finops.domain.CostRecord;
import io.finops.domain.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Pulls a normalised Cloud Billing snapshot from BigQuery.
 *
 * <p>The query targets a daily aggregate table produced from the Cloud Billing
 * detailed usage cost export (see {@code docs/real-gcp-data.md}). Credentials are
 * resolved through Application Default Credentials, so on GKE the pod uses
 * Workload Identity and no key file is mounted.</p>
 */
@Component
public class BigQueryBillingLoader {

    private static final Logger log = LoggerFactory.getLogger(BigQueryBillingLoader.class);
    private static final ZoneId BILLING_ZONE = ZoneId.of("Europe/London");

    private final BillingProperties properties;
    private final Supplier<BigQuery> clientFactory;
    private volatile BigQuery client;
    private volatile boolean resourceWarningLogged;

    @Autowired
    public BigQueryBillingLoader(BillingProperties properties) {
        this(properties, () -> BigQueryOptions.getDefaultInstance().getService());
    }

    /** Test seam: lets callers inject a pre-configured BigQuery client. */
    BigQueryBillingLoader(BillingProperties properties, Supplier<BigQuery> clientFactory) {
        this.properties = properties;
        this.clientFactory = clientFactory;
    }

    public boolean enabled() {
        return properties.bigQueryEnabled();
    }

    public BillingSnapshot load() {
        BigQuery bigQuery = client();
        BillingProperties.Gcp config = properties.getGcp();
        String projectId = projectId(config, bigQuery);

        LocalDate to = LocalDate.now(BILLING_ZONE);
        LocalDate from = to.minusDays(Math.max(1, config.getLookbackDays()));

        long started = System.nanoTime();
        List<CostRecord> records = queryCosts(bigQuery, projectId, from, to);
        log.info("Pulled {} billing line items from BigQuery in {} ms",
                records.size(), (System.nanoTime() - started) / 1_000_000);

        List<Resource> resources = queryResources(bigQuery, projectId);
        Map<String, Dataset.ProjectInfo> projects = projects(records);

        LocalDate min = records.stream().map(CostRecord::date).min(LocalDate::compareTo).orElse(from);
        LocalDate max = records.stream().map(CostRecord::date).max(LocalDate::compareTo).orElse(to);

        return new BillingSnapshot(
                List.copyOf(records),
                List.copyOf(resources),
                java.util.Collections.unmodifiableMap(projects),
                min,
                max,
                "bigquery",
                Instant.now()
        );
    }

    // ------------------------------------------------------------------
    // Costs
    // ------------------------------------------------------------------

    private List<CostRecord> queryCosts(BigQuery bigQuery, String projectId, LocalDate from, LocalDate to) {
        BillingProperties.Gcp config = properties.getGcp();
        String table = table(projectId, config.getDataset(), config.getTable());
        String sql = """
                SELECT usage_date, project_id, project_name, environment, usecase, service, sku,
                       region, zone, pricing_model, usage, unit, gross_cost, credits, net_cost
                FROM `%s`
                WHERE usage_date BETWEEN @from AND @to
                """.formatted(table);

        QueryJobConfiguration job = QueryJobConfiguration.newBuilder(sql)
                .setUseLegacySql(false)
                .addNamedParameter("from", QueryParameterValue.date(from.toString()))
                .addNamedParameter("to", QueryParameterValue.date(to.toString()))
                .setMaximumBytesBilled(config.getMaxBytesBilled())
                .build();

        List<CostRecord> records = new ArrayList<>();
        TableResult result;
        try {
            result = bigQuery.query(job);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("BigQuery billing query was interrupted", ex);
        }
        for (FieldValueList row : result.iterateAll()) {
            String date = text(row, "usage_date");
            if (date == null || date.isBlank()) {
                continue;
            }
            String project = orDefault(text(row, "project_id"), "unknown");
            String projectName = orDefault(text(row, "project_name"), project);
            String environment = orDefault(text(row, "environment"), "unknown");
            String usecase = orDefault(text(row, "usecase"), "unknown");
            String service = orDefault(text(row, "service"), "Unknown");
            String sku = orDefault(text(row, "sku"), "");
            String region = orDefault(text(row, "region"), "");
            String zone = orDefault(text(row, "zone"), "");
            String model = orDefault(text(row, "pricing_model"), "on-demand");
            double usage = number(row, "usage");
            double gross = number(row, "gross_cost");
            double credits = number(row, "credits");
            double net = number(row, "net_cost");
            double unitPrice = usage == 0 ? 0 : net / usage;

            records.add(new CostRecord(
                    LocalDate.parse(date.substring(0, 10)),
                    project,
                    projectName,
                    environment,
                    usecase,
                    service,
                    sku,
                    region,
                    zone,
                    model,
                    usage,
                    orDefault(text(row, "unit"), ""),
                    round(unitPrice),
                    round(gross),
                    round(credits),
                    round(net)
            ));
        }
        return records;
    }

    private Map<String, Dataset.ProjectInfo> projects(List<CostRecord> records) {
        Map<String, Dataset.ProjectInfo> projects = new LinkedHashMap<>();
        for (CostRecord record : records) {
            projects.put(record.projectId(), new Dataset.ProjectInfo(
                    record.projectId(),
                    record.projectName(),
                    record.environment(),
                    "Unassigned",
                    "—"
            ));
        }
        return projects;
    }

    // ------------------------------------------------------------------
    // Optional resource inventory
    // ------------------------------------------------------------------

    private List<Resource> queryResources(BigQuery bigQuery, String projectId) {
        BillingProperties.Gcp config = properties.getGcp();
        String table = table(projectId, config.getDataset(), config.getResourceTable());
        String sql = """
                SELECT id, name, type, project_id, project_name, environment, usecase, region, zone,
                       status, cpu_pct, memory_pct, disk_used_pct, last_active_days, monthly_cost,
                       machine_type, finding, recommendation, potential_savings, rule_id
                FROM `%s`
                """.formatted(table);

        try {
            QueryJobConfiguration job = QueryJobConfiguration.newBuilder(sql)
                    .setUseLegacySql(false)
                    .setMaximumBytesBilled(config.getMaxBytesBilled())
                    .build();
            List<Resource> resources = new ArrayList<>();
            TableResult result;
            try {
                result = bigQuery.query(job);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("BigQuery resource query was interrupted", ex);
            }
            for (FieldValueList row : result.iterateAll()) {
                resources.add(new Resource(
                        orDefault(text(row, "id"), ""),
                        orDefault(text(row, "name"), ""),
                        orDefault(text(row, "type"), ""),
                        orDefault(text(row, "project_id"), ""),
                        orDefault(text(row, "project_name"), ""),
                        orDefault(text(row, "environment"), ""),
                        orDefault(text(row, "usecase"), ""),
                        orDefault(text(row, "region"), ""),
                        orDefault(text(row, "zone"), ""),
                        orDefault(text(row, "status"), "active"),
                        nullableNumber(row, "cpu_pct"),
                        nullableNumber(row, "memory_pct"),
                        nullableNumber(row, "disk_used_pct"),
                        nullableInteger(row, "last_active_days"),
                        round(number(row, "monthly_cost")),
                        orDefault(text(row, "machine_type"), ""),
                        orDefault(text(row, "finding"), ""),
                        orDefault(text(row, "recommendation"), ""),
                        round(number(row, "potential_savings")),
                        orDefault(text(row, "rule_id"), "")
                ));
            }
            resourceWarningLogged = false;
            return resources;
        } catch (RuntimeException ex) {
            if (!resourceWarningLogged) {
                resourceWarningLogged = true;
                log.warn("Resource snapshot table `{}` is unavailable ({}). "
                        + "Recommendations will use billing-only rules until it is created.", table, ex.getMessage());
            }
            return List.of();
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private BigQuery client() {
        BigQuery current = client;
        if (current == null) {
            synchronized (this) {
                current = client;
                if (current == null) {
                    current = clientFactory.get();
                    client = current;
                }
            }
        }
        return current;
    }

    private static String projectId(BillingProperties.Gcp config, BigQuery bigQuery) {
        String configured = config.getProjectId();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        String detected = bigQuery.getOptions().getProjectId();
        if (detected == null || detected.isBlank()) {
            throw new IllegalStateException(
                    "No BigQuery project configured. Set finops.billing.gcp.project-id or FINOPS_BILLING_GCP_PROJECT_ID.");
        }
        return detected;
    }

    private static String table(String projectId, String dataset, String table) {
        return identifier(projectId) + "." + identifier(dataset) + "." + identifier(table);
    }

    private static String identifier(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_.:\\-]+")) {
            throw new IllegalArgumentException("Invalid BigQuery identifier: " + value);
        }
        return value;
    }

    private static String text(FieldValueList row, String column) {
        FieldValue value = row.get(column);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.getStringValue();
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static double number(FieldValueList row, String column) {
        Double value = nullableNumber(row, column);
        return value == null ? 0 : value;
    }

    private static Double nullableNumber(FieldValueList row, String column) {
        FieldValue value = row.get(column);
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return value.getDoubleValue();
        } catch (RuntimeException ex) {
            try {
                return Double.parseDouble(value.getStringValue());
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    private static Integer nullableInteger(FieldValueList row, String column) {
        Double value = nullableNumber(row, column);
        return value == null ? null : (int) Math.round(value);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
