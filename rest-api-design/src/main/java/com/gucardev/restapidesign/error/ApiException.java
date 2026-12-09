package com.gucardev.restapidesign.error;

import java.util.List;

/** An expected failure with a code from the catalogue; GlobalExceptionHandler turns it into a problem. */
public abstract class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final List<ApiErrorDetail> errors;

    protected ApiException(ErrorCode code, String message) {
        this(code, message, List.of());
    }

    protected ApiException(ErrorCode code, String message, List<ApiErrorDetail> errors) {
        super(message);
        this.code = code;
        this.errors = List.copyOf(errors);
    }

    public ErrorCode code() {
        return code;
    }

    /** Field-level details for errors[]; empty for business-rule failures. */
    public List<ApiErrorDetail> errors() {
        return errors;
    }
}
