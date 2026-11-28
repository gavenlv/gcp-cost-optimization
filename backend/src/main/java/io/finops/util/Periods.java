package io.finops.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.IsoFields;

/**
 * Period bucketing for daily, ISO-week and monthly trend series.
 */
public final class Periods {

    public enum Granularity { DAY, WEEK, MONTH }

    private Periods() {
    }

    public static Granularity parse(String value) {
        if (value == null || value.isBlank()) {
            return Granularity.DAY;
        }
        return switch (value.toLowerCase()) {
            case "week", "weekly" -> Granularity.WEEK;
            case "month", "monthly" -> Granularity.MONTH;
            default -> Granularity.DAY;
        };
    }

    public static String bucket(LocalDate date, Granularity granularity) {
        return switch (granularity) {
            case DAY -> date.toString();
            case WEEK -> "%d-W%02d".formatted(
                    date.get(IsoFields.WEEK_BASED_YEAR),
                    date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
            case MONTH -> "%d-%02d".formatted(date.getYear(), date.getMonthValue());
        };
    }

    public static LocalDate weekStart(LocalDate date) {
        return date.with(DayOfWeek.MONDAY);
    }
}
