package io.finops.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end acceptance tests that boot the real application against the
 * synthetic warehouse and exercise every public HTTP endpoint.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "finops.billing.source=synthetic",
                "spring.web.resources.cache.period=0"
        }
)
class ApiAcceptanceTest {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Autowired
    private Environment environment;

    @Test
    void metaDescribesTheWarehouseAndDeployment() throws Exception {
        HttpResponse<String> response = get("/api/meta");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("content-type").orElse("")).contains("application/json");
        assertThat(response.body())
                .contains("\"currency\":\"USD\"")
                .contains("\"deploymentRegions\"")
                .contains("\"eu-west2\"")
                .contains("\"availableMonths\"");
    }

    @Test
    void overviewReturnsKpisAndBreakdowns() throws Exception {
        HttpResponse<String> response = get("/api/overview?from=2026-11-01&to=2026-11-28");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"kpis\"")
                .contains("\"totalCost\"")
                .contains("\"byService\"")
                .contains("\"monthlyTrend\"")
                .contains("\"anomalies\"");
    }

    @Test
    void seriesSupportsMultipleDimensionsAndGranularities() throws Exception {
        HttpResponse<String> response = get(
                "/api/costs/series?from=2026-09-01&to=2026-11-28&groupBy=service&groupBy=region"
                        + "&granularity=month&top=3");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"granularity\":\"month\"")
                .contains("\"periods\":[\"2026-09\",\"2026-10\",\"2026-11\"]")
                .contains("\"groups\"")
                .contains("Other (");
    }

    @Test
    void tableReturnsSparklineRows() throws Exception {
        HttpResponse<String> response = get("/api/costs/table?from=2026-11-01&to=2026-11-28&dimension=project&limit=5");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"spark\"")
                .contains("\"avgDaily\"")
                .contains("\"share\"");
    }

    @Test
    void recordsSupportPaginationAndSorting() throws Exception {
        HttpResponse<String> response = get("/api/costs/records?from=2026-11-01&to=2026-11-28&page=1&size=5"
                + "&sort=date-asc");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"items\"")
                .contains("\"total\"")
                .contains("\"page\":1")
                .contains("\"size\":5")
                .contains("\"sort\":\"date-asc\"");
    }

    @Test
    void csvExportStreamsABomPrefixedHeader() throws Exception {
        HttpResponse<String> response = get("/api/costs/export.csv?from=2026-11-01&to=2026-11-02");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("content-type").orElse("")).contains("text/csv");
        assertThat(response.headers().firstValue("content-disposition").orElse(""))
                .contains("attachment")
                .contains("gcp-costs-2026-11-01-to-2026-11-02.csv");
        assertThat(response.body()).startsWith("\uFEFF");
        assertThat(response.body())
                .contains("date,project_id,project_name,environment,usecase,service,sku,region,zone,"
                        + "pricing_model,usage,unit,unit_price,gross_cost_eur,credits_eur,cost_eur");
        assertThat(response.body().split("\n")).hasSizeGreaterThan(2);
    }

    @Test
    void recommendationsSummariseAndSupportStatusTransitions() throws Exception {
        HttpResponse<String> list = get("/api/recommendations?status=open&sort=savings&minSavings=1000");

        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.body())
                .contains("\"summary\"")
                .contains("\"openCount\"")
                .contains("rec-bq-editions")
                .contains("rec-cdn-origin");

        HttpResponse<String> accepted = patch("/api/recommendations/rec-bq-editions", "{\"status\":\"accepted\"}");
        assertThat(accepted.statusCode()).isEqualTo(200);
        assertThat(accepted.body()).contains("\"id\":\"rec-bq-editions\"").contains("\"status\":\"accepted\"");

        HttpResponse<String> restored = patch("/api/recommendations/rec-bq-editions", "{\"status\":\"open\"}");
        assertThat(restored.statusCode()).isEqualTo(200);

        assertThat(patch("/api/recommendations/rec-bq-editions", "{\"status\":\"archived\"}").statusCode())
                .isEqualTo(400);
        assertThat(patch("/api/recommendations/does-not-exist", "{\"status\":\"accepted\"}").statusCode())
                .isEqualTo(404);
    }

    @Test
    void resourcesExposeInventoryFindingsAndFilters() throws Exception {
        HttpResponse<String> response = get("/api/resources?type=VM&maxCpu=20&minSavings=0");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"summary\"")
                .contains("\"items\"")
                .contains("\"potentialSavings\"");
    }

    @Test
    void resourceFootprintReportsSizesByService() throws Exception {
        HttpResponse<String> response = get("/api/resources/footprint?env=production");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"summary\"")
                .contains("\"windowDays\":30")
                .contains("\"services\"")
                .contains("\"service\":\"Compute Engine\"")
                .contains("\"service\":\"Cloud Storage\"")
                .contains("\"service\":\"Cloud SQL\"")
                .contains("\"service\":\"Cloud Logging\"")
                .contains("\"sizeGb\"")
                .contains("\"dailyIngestGb\"");

        HttpResponse<String> filtered = get("/api/resources/footprint?service=Cloud%20Storage");
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(filtered.body())
                .contains("\"service\":\"Cloud Storage\"")
                .doesNotContain("\"service\":\"Compute Engine\"");
    }

    @Test
    void resourceFootprintDetailsDrillDownByWildcardAndLabel() throws Exception {
        HttpResponse<String> response = get(
                "/api/resources/footprint/details?service=Compute%20Engine&name=checkout-*&sort=cost&direction=desc");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"summary\"")
                .contains("\"labels\"")
                .contains("\"items\"")
                .contains("\"name\":\"checkout-api-01\"")
                .contains("\"monthlyCost\"")
                .doesNotContain("\"name\":\"kafka-broker-01\"");

        HttpResponse<String> labelled = get(
                "/api/resources/footprint/details?label=env%3Dproduction&maxCost=100");
        assertThat(labelled.statusCode()).isEqualTo(200);
        assertThat(labelled.body())
                .contains("\"env\":\"production\"")
                .contains("\"monthlyCost\"");
    }

    @Test
    void anomaliesExposeSeveritySummary() throws Exception {
        HttpResponse<String> response = get("/api/anomalies?severity=high");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"items\"")
                .contains("\"summary\"")
                .contains("\"high\"");
    }

    @Test
    void budgetsFallBackForInvalidMonths() throws Exception {
        HttpResponse<String> current = get("/api/budgets");
        assertThat(current.statusCode()).isEqualTo(200);
        assertThat(current.body()).contains("\"items\"").contains("\"totalBudget\"").contains("\"months\"");

        HttpResponse<String> invalid = get("/api/budgets?month=not-a-month");
        assertThat(invalid.statusCode()).isEqualTo(200);
        assertThat(invalid.body()).contains("\"month\":\"2026-11\"");
    }

    @Test
    void pricingCatalogueIsServed() throws Exception {
        HttpResponse<String> response = get("/api/pricing");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"currency\":\"USD\"")
                .contains("\"services\"")
                .contains("Compute Engine");
    }

    @Test
    void deploymentAndDatasetSummaryAreAvailable() throws Exception {
        HttpResponse<String> deployment = get("/api/deployment");
        assertThat(deployment.statusCode()).isEqualTo(200);
        assertThat(deployment.body()).contains("eu-west2").contains("eu-west1").contains("Primary");

        HttpResponse<String> summary = get("/api/dataset/summary");
        assertThat(summary.statusCode()).isEqualTo(200);
        assertThat(summary.body())
                .contains("\"lineItems\"")
                .contains("\"projects\":8")
                .contains("\"currency\":\"USD\"");
    }

    @Test
    void dataSourceStatusAndRefreshWorkInSyntheticMode() throws Exception {
        HttpResponse<String> status = get("/api/data-source");
        assertThat(status.statusCode()).isEqualTo(200);
        assertThat(status.body())
                .contains("\"enabled\":false")
                .contains("\"configuredSource\":\"synthetic\"")
                .contains("\"source\":\"synthetic\"");

        HttpResponse<String> refreshed = post("/api/data-source/refresh");
        assertThat(refreshed.statusCode()).isEqualTo(200);
        assertThat(refreshed.body()).contains("\"enabled\":false").contains("\"lineItems\"");
    }

    @Test
    void singlePageRoutesForwardToIndex() throws Exception {
        for (String route : List.of("/", "/overview", "/explorer", "/trends", "/recommendations",
                "/resources", "/inventory", "/governance", "/pricing")) {
            HttpResponse<String> response = get(route);
            assertThat(response.statusCode()).as(route).isEqualTo(200);
            assertThat(response.headers().firstValue("content-type").orElse("")).as(route).contains("text/html");
            assertThat(response.body()).as(route).contains("id=\"root\"");
        }
    }

    // ------------------------------------------------------------------
    // HTTP helpers
    // ------------------------------------------------------------------

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(uri(path)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> patch(String path, String json) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(uri(path))
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString(json))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        String port = environment.getProperty("local.server.port");
        return URI.create("http://localhost:" + port + path);
    }
}
