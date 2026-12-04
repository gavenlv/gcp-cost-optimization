package io.finops.gke;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translates a GKE machine type into capacity and a monthly list price so node
 * capacity can be turned into the cost each pod reserves.
 */
public final class NodePricing {

    private static final Pattern GPU_TYPE = Pattern.compile("a2-highgpu-(\\d+)g");
    private static final Pattern GENERIC_TYPE = Pattern.compile("([a-z]\\d+)-(standard|highmem|highcpu)-(\\d+)");

    private NodePricing() {
    }

    public record Machine(String type, double cores, double memoryGb, int gpus) {
    }

    /** Parses a machine type, falling back to measured capacity when the type is unknown. */
    public static Machine parse(String machineType, double fallbackCores, double fallbackMemoryGb) {
        String type = machineType == null ? "" : machineType.trim().toLowerCase();
        switch (type) {
            case "e2-micro" -> {
                return new Machine(type, 2, 1, 0);
            }
            case "e2-small" -> {
                return new Machine(type, 2, 2, 0);
            }
            case "e2-medium" -> {
                return new Machine(type, 2, 4, 0);
            }
            default -> {
            }
        }
        Matcher gpu = GPU_TYPE.matcher(type);
        if (gpu.matches()) {
            int count = Integer.parseInt(gpu.group(1));
            return new Machine(type, 12 * count, 85 * count, count);
        }
        Matcher generic = GENERIC_TYPE.matcher(type);
        if (generic.matches()) {
            double cores = Integer.parseInt(generic.group(3));
            double memoryPerCore = switch (generic.group(2)) {
                case "highmem" -> 8;
                case "highcpu" -> 1;
                default -> 4;
            };
            return new Machine(type, cores, cores * memoryPerCore, 0);
        }
        if (fallbackCores <= 0) {
            return new Machine(type.isBlank() ? "unknown" : type, 0, 0, 0);
        }
        return new Machine(type.isBlank() ? inferMachineType(fallbackCores, fallbackMemoryGb) : type,
                fallbackCores, fallbackMemoryGb, 0);
    }

    /** Guesses a machine family from allocatable capacity, used when Monitoring omits the type. */
    public static String inferMachineType(double cores, double memoryGb) {
        double rounded = Math.max(2, Math.round(cores / 2.0) * 2);
        if (cores <= 0) {
            return "unknown";
        }
        double perCore = memoryGb / cores;
        String family = perCore >= 6 ? "n2-highmem" : perCore <= 2 ? "n2-highcpu" : "n2-standard";
        return family + "-" + (int) rounded;
    }

    public static double monthlyCost(Machine machine, GkeProperties.Pricing pricing) {
        String type = machine.type() == null ? "" : machine.type();
        double coreRate;
        double ramRate;
        if (type.startsWith("e2")) {
            coreRate = pricing.getE2CoreHour();
            ramRate = pricing.getE2RamGbHour();
        } else if (type.startsWith("c3")) {
            coreRate = pricing.getC3CoreHour();
            ramRate = pricing.getC3RamGbHour();
        } else {
            coreRate = pricing.getN2CoreHour();
            ramRate = pricing.getN2RamGbHour();
        }
        double compute = (machine.cores() * coreRate + machine.memoryGb() * ramRate) * pricing.getHoursPerMonth();
        return compute + machine.gpus() * pricing.getGpuMonthly();
    }

    static double round(double value, int places) {
        double factor = Math.pow(10, places);
        return Math.round(value * factor) / factor;
    }
}
