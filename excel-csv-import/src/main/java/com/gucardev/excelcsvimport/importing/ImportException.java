package com.gucardev.excelcsvimport.importing;

import java.util.List;

/** An import that stops: the response is a problem with {@code code}, and {@code errors[]} when there are any. */
public class ImportException extends RuntimeException {

    private final ImportErrorCode code;
    private final List<ImportError> errors;
    private final int errorCount;

    public ImportException(ImportErrorCode code, String detail) {
        this(code, detail, List.of(), 0);
    }

    public ImportException(ImportErrorCode code, String detail, List<ImportError> errors, int errorCount) {
        super(detail);
        this.code = code;
        this.errors = List.copyOf(errors);
        this.errorCount = errorCount;
    }

    static ImportException invalid(String detail, List<ImportError> errors) {
        return new ImportException(ImportErrorCode.IMPORT_INVALID, detail, errors, errors.size());
    }

    public ImportErrorCode code() {
        return code;
    }

    public List<ImportError> errors() {
        return errors;
    }

    /** All errors found; {@link #errors()} may list only the first of them. */
    public int errorCount() {
        return errorCount;
    }
}
