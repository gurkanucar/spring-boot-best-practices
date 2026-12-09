package com.gucardev.excelcsvimport.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CellValuesTest {

    @ParameterizedTest
    @CsvSource({"12.50, 12.50", "0, 0", "12, 12", "1234.5, 1234.5"})
    void pricesAsWritten(String text, BigDecimal expected) {
        assertThat(CellValues.price(text, false).value()).isEqualByComparingTo(expected);
    }

    /**
     * {@code 1.234} is 1234 with a Turkish thousands separator or 1.234 with a decimal point: refused, never
     * guessed. In a workbook number cell there is no doubt, and the value simply has too many decimals.
     */
    @ParameterizedTest
    @CsvSource({
            "1.234, false, AMBIGUOUS_NUMBER",
            "12.345, false, AMBIGUOUS_NUMBER",
            "1.234.567, false, AMBIGUOUS_NUMBER",
            "1.234, true, TOO_PRECISE",
            "0.125, false, TOO_PRECISE",
            "'1,5', false, INVALID_NUMBER",
            "12 TL, false, INVALID_NUMBER",
            "1e3, false, INVALID_NUMBER",
            "-1, false, NEGATIVE",
            "100000000000, false, TOO_LARGE"})
    void priceProblems(String text, boolean numericCell, String code) {
        assertThat(CellValues.price(text, numericCell).code()).isEqualTo(code);
    }

    @ParameterizedTest
    @CsvSource({"2024-02-29, false, 2024-02-29", "45292, true, 2024-01-01", "45292.75, true, 2024-01-01"})
    void dates(String text, boolean numericCell, LocalDate expected) {
        assertThat(CellValues.date(text, numericCell).value()).isEqualTo(expected);
    }

    /** {@code 2024} is not read as day 2024 after 1899-12-30 (a 1905 date): only number cells are serials. */
    @ParameterizedTest
    @CsvSource({"2023-02-29, false", "29.02.2024, false", "2024, false", "45292, false", "2024-1-5, false",
            "0, true", "-3, true", "1E+999999999, true"})
    void dateProblems(String text, boolean numericCell) {
        assertThat(CellValues.date(text, numericCell).code()).isEqualTo("INVALID_DATE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "1", "yes", "evet", "EVET", "Yes"})
    void trueValues(String text) {
        assertThat(CellValues.bool(text).value()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "0", "no", "hayır", "hayir", "HAYIR"})
    void falseValues(String text) {
        assertThat(CellValues.bool(text).value()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"y", "2", "on", "doğru"})
    void booleanProblems(String text) {
        assertThat(CellValues.bool(text).code()).isEqualTo("INVALID_BOOLEAN");
    }

    /** A serial is checked for its form before it is parsed: rounding 1E+9999999 would build a 10-million-digit number. */
    @ParameterizedTest
    @CsvSource({"1E+9999999", "1E+999999", "4.5E4", "'45292,5'"})
    void aSerialMustBeAPlainNumber(String text) {
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofMillis(200),
                () -> assertThat(CellValues.date(text, true).code()).isEqualTo("INVALID_DATE"));
    }
}
