package io.finops.util;

import io.finops.util.Periods.Granularity;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class PeriodsTest {

    @Test
    void parseDefaultsToDayForMissingOrUnknownValues() {
        assertThat(Periods.parse(null)).isEqualTo(Granularity.DAY);
        assertThat(Periods.parse("")).isEqualTo(Granularity.DAY);
        assertThat(Periods.parse("  ")).isEqualTo(Granularity.DAY);
        assertThat(Periods.parse("fortnight")).isEqualTo(Granularity.DAY);
    }

    @Test
    void parseIsCaseInsensitiveAndAcceptsAdverbs() {
        assertThat(Periods.parse("week")).isEqualTo(Granularity.WEEK);
        assertThat(Periods.parse("WEEKLY")).isEqualTo(Granularity.WEEK);
        assertThat(Periods.parse("month")).isEqualTo(Granularity.MONTH);
        assertThat(Periods.parse("Monthly")).isEqualTo(Granularity.MONTH);
        assertThat(Periods.parse("day")).isEqualTo(Granularity.DAY);
    }

    @Test
    void bucketFormatsEachGranularity() {
        LocalDate date = LocalDate.of(2026, 1, 5);
        assertThat(Periods.bucket(date, Granularity.DAY)).isEqualTo("2026-01-05");
        assertThat(Periods.bucket(date, Granularity.WEEK)).isEqualTo("2026-W02");
        assertThat(Periods.bucket(date, Granularity.MONTH)).isEqualTo("2026-01");
    }

    @Test
    void bucketPadsSingleDigitMonths() {
        assertThat(Periods.bucket(LocalDate.of(2026, 3, 9), Granularity.MONTH)).isEqualTo("2026-03");
        assertThat(Periods.bucket(LocalDate.of(2026, 3, 9), Granularity.WEEK)).isEqualTo("2026-W11");
    }

    @Test
    void weekStartMovesSundayBackToMonday() {
        assertThat(Periods.weekStart(LocalDate.of(2026, 1, 4))).isEqualTo(LocalDate.of(2025, 12, 29));
        assertThat(Periods.weekStart(LocalDate.of(2026, 1, 5))).isEqualTo(LocalDate.of(2026, 1, 5));
    }
}
