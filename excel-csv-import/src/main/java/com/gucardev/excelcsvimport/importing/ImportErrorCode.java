package com.gucardev.excelcsvimport.importing;

import org.springframework.http.HttpStatus;

/** The {@code code} member of every error response. */
public enum ImportErrorCode {
    /** Not an .xlsx or .csv, or one that cannot be opened. */
    UNSUPPORTED_FILE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    /** A CSV that is not UTF-8 (typically Excel's "CSV" in a Turkish locale: Windows-1254). */
    NOT_UTF8(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    /** An .xlsx that inflates past the limit: a zip bomb, or simply too much. */
    UNZIPPED_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    /** The file was read but its content has errors; nothing was saved. */
    IMPORT_INVALID(HttpStatus.UNPROCESSABLE_CONTENT),
    /** Another import (or writer) added one of these SKUs meanwhile; nothing was saved. */
    CONCURRENT_IMPORT(HttpStatus.CONFLICT),
    // what Spring MVC raises before a controller runs
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ImportErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    /**
     * For errors Spring MVC raises itself, where only the status is known: 413 there is the multipart size limit.
     */
    public static ImportErrorCode forStatus(int status) {
        return switch (status) {
            case 400 -> MALFORMED_REQUEST;
            case 404 -> RESOURCE_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 413 -> FILE_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 503 -> SERVICE_UNAVAILABLE;
            default -> status < 500 ? MALFORMED_REQUEST : INTERNAL_ERROR;
        };
    }
}
