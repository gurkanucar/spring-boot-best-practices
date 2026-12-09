package com.gucardev.excelcsvimport.importing;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a file contains, before any typing: the header row and the non-blank data rows.
 *
 * @param headers column names, trimmed, in file order
 */
public record RowSource(List<String> headers, List<Row> rows) {

    /**
     * @param number   row number in the file (the header row is 1 when it is the first line)
     * @param cells    header → trimmed cell text ({@code ""} for an empty cell)
     * @param numeric  headers whose cell is a number cell of a workbook: only those may be Excel date serials
     * @param formulas headers whose cell is a formula without a computed value in the file
     * @param problems what is wrong with the row as read (a too long cell, a cell without a header)
     */
    public record Row(int number, Map<String, String> cells, Set<String> numeric, Set<String> formulas,
                      List<ImportError> problems) {
    }
}
