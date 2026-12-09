package com.gucardev.excelcsvimport.importing;

import java.util.List;

/**
 * Outcome of an import or a dry run. Counts compare the file with the stored products.
 *
 * @param applied    whether anything was saved (never on a dry run)
 * @param unchanged  rows equal to the stored product
 * @param errorCount all errors found; {@code errors} lists at most {@code product-import.max-errors} of them
 */
public record ImportReport(boolean applied, int created, int updated, int unchanged, int errorCount,
                           List<ImportError> errors) {
}
