package io.finops.billing;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the billing pull loop. The default source is the bundled
 * synthetic warehouse; set {@code finops.billing.source=bigquery} to pull the
 * Cloud Billing export through BigQuery instead.
 */
@ConfigurationProperties(prefix = "finops.billing")
public class BillingProperties {

    private String source = "synthetic";
    private long refreshIntervalSeconds = 300;
    private final Gcp gcp = new Gcp();

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public long getRefreshIntervalSeconds() {
        return refreshIntervalSeconds;
    }

    public void setRefreshIntervalSeconds(long refreshIntervalSeconds) {
        this.refreshIntervalSeconds = refreshIntervalSeconds;
    }

    public Gcp getGcp() {
        return gcp;
    }

    public boolean bigQueryEnabled() {
        return "bigquery".equalsIgnoreCase(source);
    }

    public static class Gcp {

        private String projectId = "";
        private String dataset = "finops";
        private String table = "agg_daily";
        private String resourceTable = "resource_snapshot";
        private long maxBytesBilled = 500_000_000L;
        private int lookbackDays = 400;

        public String getProjectId() {
            return projectId;
        }

        public void setProjectId(String projectId) {
            this.projectId = projectId;
        }

        public String getDataset() {
            return dataset;
        }

        public void setDataset(String dataset) {
            this.dataset = dataset;
        }

        public String getTable() {
            return table;
        }

        public void setTable(String table) {
            this.table = table;
        }

        public String getResourceTable() {
            return resourceTable;
        }

        public void setResourceTable(String resourceTable) {
            this.resourceTable = resourceTable;
        }

        public long getMaxBytesBilled() {
            return maxBytesBilled;
        }

        public void setMaxBytesBilled(long maxBytesBilled) {
            this.maxBytesBilled = maxBytesBilled;
        }

        public int getLookbackDays() {
            return lookbackDays;
        }

        public void setLookbackDays(int lookbackDays) {
            this.lookbackDays = lookbackDays;
        }
    }
}
