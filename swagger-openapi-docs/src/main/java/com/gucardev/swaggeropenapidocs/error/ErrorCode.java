package com.gucardev.swaggeropenapidocs.error;

import java.util.Locale;
import org.springframework.http.HttpStatus;

// The catalogue of everything that can go wrong. code (the constant name) and type are the
// contract clients code against; title and detail are for people and may be reworded.
// The same catalogue writes the documented error responses (see ErrorResponsesCustomizer).
public enum ErrorCode {
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "Product not found", "No product with id %s"),
    SKU_TAKEN(HttpStatus.CONFLICT, "SKU already exists", "A product with SKU %s already exists"),
    VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_CONTENT, "Validation failed", "One or more fields are invalid"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Malformed request", "The request could not be read"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Not found", "No such endpoint"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed",
            "This endpoint does not support the method"),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Not acceptable", "The response cannot be produced in that format"),
    CONTENT_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "Content too large", "The request body is too large"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type", "Send application/json"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable", "Try again later"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error",
            "Something went wrong; quote the traceId when reporting it");

    private static final String TYPE_PREFIX = "urn:swagger-openapi-docs:problem:";

    private final HttpStatus status;
    private final String title;
    private final String detail;

    ErrorCode(HttpStatus status, String title, String detail) {
        this.status = status;
        this.title = title;
        this.detail = detail;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    /** The detail template; {@code %s} placeholders are filled from {@link ApiException#detailArgs()}. */
    public String detail() {
        return detail;
    }

    public String detail(Object... args) {
        return args.length == 0 ? detail : String.format(detail, args);
    }

    /** The code for an error that carries only a status (Spring MVC exceptions, the /error path). */
    public static ErrorCode forStatus(int status) {
        return switch (status) {
            case 400 -> MALFORMED_REQUEST;
            case 404 -> RESOURCE_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 413 -> CONTENT_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 422 -> VALIDATION_FAILED;
            case 503 -> SERVICE_UNAVAILABLE;
            default -> INTERNAL_ERROR;
        };
    }

    /** RFC 9457 {@code type}: a URN that never changes, e.g. {@code urn:swagger-openapi-docs:problem:sku-taken}. */
    public String type() {
        return TYPE_PREFIX + name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
