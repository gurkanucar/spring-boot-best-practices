package com.gucardev.excelcsvimport.importing;

/**
 * One problem of an import.
 *
 * @param row   row number in the file (the header row is usually 1); 0 for the file as a whole
 * @param field column name, {@code "file"} or {@code "header"}
 */
public record ImportError(int row, String field, String code, String message) {

    static ImportError ofFile(String code, String message) {
        return new ImportError(0, "file", code, message);
    }
}
