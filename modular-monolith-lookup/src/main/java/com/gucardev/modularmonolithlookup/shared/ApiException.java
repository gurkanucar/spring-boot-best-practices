package com.gucardev.modularmonolithlookup.shared;

import java.util.List;

/** An expected failure; {@link GlobalExceptionHandler} turns it into a problem response. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final List<FieldProblem> errors;

    public ApiException(ErrorCode code, String detail) {
        this(code, detail, List.of());
    }

    public ApiException(ErrorCode code, String detail, List<FieldProblem> errors) {
        super(detail);
        this.code = code;
        this.errors = List.copyOf(errors);
    }

    /** A 400 listing every field problem found. */
    public static ApiException invalid(List<FieldProblem> errors) {
        return new ApiException(CommonErrorCode.VALIDATION_FAILED, "The request did not pass validation", errors);
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldProblem> errors() {
        return errors;
    }
}
