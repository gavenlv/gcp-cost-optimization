package io.finops.billing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BillingPropertiesTest {

    @Test
    void providesSyntheticDefaults() {
        BillingProperties properties = new BillingProperties();

        assertThat(properties.getSource()).isEqualTo("synthetic");
        assertThat(properties.getRefreshIntervalSeconds()).isEqualTo(300);
        assertThat(properties.bigQueryEnabled()).isFalse();
        assertThat(properties.getGcp().getProjectId()).isEmpty();
        assertThat(properties.getGcp().getDataset()).isEqualTo("finops");
        assertThat(properties.getGcp().getTable()).isEqualTo("agg_daily");
        assertThat(properties.getGcp().getResourceTable()).isEqualTo("resource_snapshot");
        assertThat(properties.getGcp().getMaxBytesBilled()).isEqualTo(500_000_000L);
        assertThat(properties.getGcp().getLookbackDays()).isEqualTo(400);
    }

    @Test
    void detectsBigQuerySourceCaseInsensitively() {
        BillingProperties properties = new BillingProperties();

        properties.setSource("BigQuery");
        assertThat(properties.bigQueryEnabled()).isTrue();

        properties.setSource("BIGQUERY");
        assertThat(properties.bigQueryEnabled()).isTrue();

        properties.setSource("synthetic");
        assertThat(properties.bigQueryEnabled()).isFalse();
    }

    @Test
    void exposesMutableConfiguration() {
        BillingProperties properties = new BillingProperties();
        properties.setSource("bigquery");
        properties.setRefreshIntervalSeconds(60);
        properties.getGcp().setProjectId("my-project");
        properties.getGcp().setDataset("billing");
        properties.getGcp().setTable("daily");
        properties.getGcp().setResourceTable("resources");
        properties.getGcp().setMaxBytesBilled(1_000);
        properties.getGcp().setLookbackDays(30);

        assertThat(properties.getSource()).isEqualTo("bigquery");
        assertThat(properties.getRefreshIntervalSeconds()).isEqualTo(60);
        assertThat(properties.getGcp().getProjectId()).isEqualTo("my-project");
        assertThat(properties.getGcp().getDataset()).isEqualTo("billing");
        assertThat(properties.getGcp().getTable()).isEqualTo("daily");
        assertThat(properties.getGcp().getResourceTable()).isEqualTo("resources");
        assertThat(properties.getGcp().getMaxBytesBilled()).isEqualTo(1_000);
        assertThat(properties.getGcp().getLookbackDays()).isEqualTo(30);
    }
}
