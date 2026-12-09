package com.gucardev.jsonrulesengine.web;

import org.springframework.http.HttpStatus;

/** The {@code code} member of every error response. */
enum RulesErrorCode {
    /** The rule has errors; {@code errors[]} has each with its JSON Pointer. Nothing was evaluated. */
    RULE_INVALID(HttpStatus.UNPROCESSABLE_CONTENT),
    /** The rule is valid but its evaluation failed, e.g. over the step budget. */
    EVALUATION_FAILED(HttpStatus.UNPROCESSABLE_CONTENT),
    BATCH_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    // what Spring MVC raises before a controller runs
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE),
    CONTENT_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    RulesErrorCode(HttpStatus status) {
        this.status = status;
    }

    HttpStatus status() {
        return status;
    }

    /** For errors Spring MVC raises itself, where only the status is known. */
    static RulesErrorCode forStatus(int status) {
        return switch (status) {
            case 400 -> MALFORMED_REQUEST;
            case 404 -> RESOURCE_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 413 -> CONTENT_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 503 -> SERVICE_UNAVAILABLE;
            default -> status < 500 ? MALFORMED_REQUEST : INTERNAL_ERROR;
        };
    }
}
