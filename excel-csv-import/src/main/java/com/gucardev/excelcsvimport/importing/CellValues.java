package com.gucardev.excelcsvimport.importing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Typing of cell text. Text (every CSV cell, and text cells of a workbook) is read exactly as written and never
 * guessed; only workbook number cells are numbers, and only those can be Excel date serials.
 */
final class CellValues {

    /** {@code 1.234}, {@code 12.345}, {@code 1.234.567}: thousands-grouped or a decimal? Nobody can tell. */
    private static final Pattern GROUPED = Pattern.compile("[1-9]\\d{0,2}(\\.\\d{3})+");
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");
    /** A day serial as the reader writes number cells: plain digits, at most 7 before the point (9999-12-31). */
    private static final Pattern SERIAL = Pattern.compile("\\d{1,7}(\\.\\d+)?");
    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    /** Day 0 of Excel's 1900 date system, as it really counts from 1900-03-01 on. */
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);
    /** 1900-03-01: before it Excel's day numbers are off by one (it believes 1900 was a leap year). */
    private static final long FIRST_SERIAL = 61;
    /** 9999-12-31. */
    private static final long LAST_SERIAL = 2_958_465;
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");

    private CellValues() {
    }

    /** A typed value, or the code and message of why the text is not one. */
    record Result<T>(T value, String code, String message) {

        static <T> Result<T> of(T value) {
            return new Result<>(value, null, null);
        }

        static <T> Result<T> error(String code, String message) {
            return new Result<>(null, code, message);
        }

        boolean ok() {
            return code == null;
        }
    }

    /** A non-negative amount with at most two decimals. */
    static Result<BigDecimal> price(String text, boolean numericCell) {
        if (!numericCell && GROUPED.matcher(text).matches()) {
            return Result.error("AMBIGUOUS_NUMBER", "\"" + text + "\" could be read with a thousands separator or "
                    + "a decimal point; write 1234 or 1.23 (a dot for decimals, no thousands separators)");
        }
        if (!PLAIN_NUMBER.matcher(text).matches()) {
            return Result.error("INVALID_NUMBER",
                    "Not a number; write it like 1234.50 (a dot for decimals, no thousands separators or currency)");
        }
        BigDecimal number = new BigDecimal(text);
        if (number.signum() < 0) {
            return Result.error("NEGATIVE", "Must not be negative");
        }
        if (number.stripTrailingZeros().scale() > 2) {
            return Result.error("TOO_PRECISE", "At most two decimals");
        }
        if (number.compareTo(MAX_PRICE) > 0) {
            return Result.error("TOO_LARGE", "At most " + MAX_PRICE.toPlainString());
        }
        return Result.of(number.scale() < 0 ? number.setScale(0, RoundingMode.UNNECESSARY) : number);
    }

    /** {@code yyyy-MM-dd} as text; in a number cell, an Excel day serial (a time of day is dropped). */
    static Result<LocalDate> date(String text, boolean numericCell) {
        if (numericCell) {
            if (!SERIAL.matcher(text).matches()) {
                // checked before parsing: rounding 1E+9999999 would build a 10-million-digit number
                return Result.error("INVALID_DATE", "Not a date between 1900-03-01 and 9999-12-31");
            }
            try {
                long serial = new BigDecimal(text).setScale(0, RoundingMode.FLOOR).longValueExact();
                if (serial >= FIRST_SERIAL && serial <= LAST_SERIAL) {
                    return Result.of(EXCEL_EPOCH.plusDays(serial));
                }
            } catch (NumberFormatException | ArithmeticException e) {
                // falls through to the error
            }
            return Result.error("INVALID_DATE", "Not a date between 1900-03-01 and 9999-12-31");
        }
        if (ISO_DATE.matcher(text).matches()) {
            try {
                // ISO_LOCAL_DATE resolves strictly: 2023-02-29 is an error, not 2023-02-28
                return Result.of(LocalDate.parse(text));
            } catch (DateTimeParseException e) {
                // falls through to the error
            }
        }
        return Result.error("INVALID_DATE", "Not a date; write it as yyyy-MM-dd, e.g. 2024-01-31");
    }

    static Result<Boolean> bool(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "true", "1", "yes", "evet" -> Result.of(true);
            // "HAYIR".toLowerCase(Locale.ROOT) is "hayir"; "hayır" is how it is usually typed
            case "false", "0", "no", "hayır", "hayir" -> Result.of(false);
            default -> Result.error("INVALID_BOOLEAN", "Use true/false, yes/no, evet/hayır or 1/0");
        };
    }
}
