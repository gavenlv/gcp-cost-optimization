package io.finops.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTest {

    @Test
    void writesPlainValuesWithTrailingNewline() {
        assertThat(Csv.row("a", 1, 2.5, true)).isEqualTo("a,1,2.5,true\n");
    }

    @Test
    void writesEmptyLineWhenNoValues() {
        assertThat(Csv.row()).isEqualTo("\n");
    }

    @Test
    void quotesValuesContainingSeparatorsQuotesOrNewlines() {
        assertThat(Csv.row("a,b")).isEqualTo("\"a,b\"\n");
        assertThat(Csv.row("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"\n");
        assertThat(Csv.row("line\nbreak")).isEqualTo("\"line\nbreak\"\n");
        assertThat(Csv.row("carriage\rreturn")).isEqualTo("\"carriage\rreturn\"\n");
    }

    @Test
    void rendersNullAsEmptyField() {
        assertThat(Csv.row(null, "x", null)).isEqualTo(",x,\n");
    }
}
