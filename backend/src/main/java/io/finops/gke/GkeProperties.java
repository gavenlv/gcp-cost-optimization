package io.finops.gke;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuration for the GKE usage scan.
 *
 * <p>{@code synthetic} keeps the bundled deterministic cluster inventory so the
 * product runs without credentials; {@code monitoring} pulls the pod and node
 * time series from the Cloud Monitoring API on the hourly scan interval.</p>
 */
@ConfigurationProperties(prefix = "finops.gke")
public class GkeProperties {

    private String source = "synthetic";
    private long scanIntervalSeconds = 3600;
    private int windowMinutes = 60;
    private List<String> projectIds = new ArrayList<>();
    private final LabelKeys labels = new LabelKeys();
    private final Pricing pricing = new Pricing();

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public long getScanIntervalSeconds() {
        return scanIntervalSeconds;
    }

    public void setScanIntervalSeconds(long scanIntervalSeconds) {
        this.scanIntervalSeconds = scanIntervalSeconds;
    }

    public int getWindowMinutes() {
        return windowMinutes;
    }

    public void setWindowMinutes(int windowMinutes) {
        this.windowMinutes = windowMinutes;
    }

    public List<String> getProjectIds() {
        return projectIds;
    }

    public void setProjectIds(List<String> projectIds) {
        this.projectIds = projectIds;
    }

    public LabelKeys getLabels() {
        return labels;
    }

    public Pricing getPricing() {
        return pricing;
    }

    public boolean monitoringEnabled() {
        return "monitoring".equalsIgnoreCase(source) || "api".equalsIgnoreCase(source);
    }

    /** Label maps that translate Kubernetes names onto FinOps dimensions. */
    public static class LabelKeys {

        private Map<String, String> clusterEnvironments = new LinkedHashMap<>();
        private Map<String, String> namespaceUsecases = new LinkedHashMap<>();

        public Map<String, String> getClusterEnvironments() {
            return clusterEnvironments;
        }

        public void setClusterEnvironments(Map<String, String> clusterEnvironments) {
            this.clusterEnvironments = clusterEnvironments;
        }

        public Map<String, String> getNamespaceUsecases() {
            return namespaceUsecases;
        }

        public void setNamespaceUsecases(Map<String, String> namespaceUsecases) {
            this.namespaceUsecases = namespaceUsecases;
        }
    }

    /** EU list rates used to price node capacity and therefore pod cost attribution. */
    public static class Pricing {

        private double e2CoreHour = 0.0214;
        private double e2RamGbHour = 0.0028;
        private double n2CoreHour = 0.0381;
        private double n2RamGbHour = 0.0051;
        private double c3CoreHour = 0.0415;
        private double c3RamGbHour = 0.0055;
        private double gpuMonthly = 1200;
        private double hoursPerMonth = 730;

        public double getE2CoreHour() {
            return e2CoreHour;
        }

        public void setE2CoreHour(double e2CoreHour) {
            this.e2CoreHour = e2CoreHour;
        }

        public double getE2RamGbHour() {
            return e2RamGbHour;
        }

        public void setE2RamGbHour(double e2RamGbHour) {
            this.e2RamGbHour = e2RamGbHour;
        }

        public double getN2CoreHour() {
            return n2CoreHour;
        }

        public void setN2CoreHour(double n2CoreHour) {
            this.n2CoreHour = n2CoreHour;
        }

        public double getN2RamGbHour() {
            return n2RamGbHour;
        }

        public void setN2RamGbHour(double n2RamGbHour) {
            this.n2RamGbHour = n2RamGbHour;
        }

        public double getC3CoreHour() {
            return c3CoreHour;
        }

        public void setC3CoreHour(double c3CoreHour) {
            this.c3CoreHour = c3CoreHour;
        }

        public double getC3RamGbHour() {
            return c3RamGbHour;
        }

        public void setC3RamGbHour(double c3RamGbHour) {
            this.c3RamGbHour = c3RamGbHour;
        }

        public double getGpuMonthly() {
            return gpuMonthly;
        }

        public void setGpuMonthly(double gpuMonthly) {
            this.gpuMonthly = gpuMonthly;
        }

        public double getHoursPerMonth() {
            return hoursPerMonth;
        }

        public void setHoursPerMonth(double hoursPerMonth) {
            this.hoursPerMonth = hoursPerMonth;
        }
    }
}
