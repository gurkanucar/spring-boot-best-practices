package com.gucardev.restapidesign.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Single exit point for error responses: every problem carries a {@link ErrorCode}. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemDetailFactory problems;

    public GlobalExceptionHandler(ProblemDetailFactory problems) {
        this.problems = problems;
    }

    /** Expected failures: not found, business-rule conflicts, If-Match preconditions. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        return respond(problems.of(ex.code(), ex.getMessage(), ex.errors(), instanceOf(request)));
    }

    /** @Valid @RequestBody violation: field-level errors from Bean Validation. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        List<ApiErrorDetail> errors = ex.getBindingResult().getFieldErrors().stream().map(ApiErrorDetail::of).toList();
        return ResponseEntity.badRequest().body(validationFailed(errors, instanceOf(request)));
    }

    /** PATCH validates its merged DTO using the same constraints as PUT. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {
        List<ApiErrorDetail> errors = ex.getConstraintViolations().stream()
                .map(v -> new ApiErrorDetail(v.getPropertyPath().toString(),
                        v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName(),
                        v.getMessage(), v.getInvalidValue()))
                .toList();
        return respond(validationFailed(errors, instanceOf(request)));
    }

    /** Malformed query params (an unknown ?sort= field, a bad If-Match) - never reached business logic. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        return respond(problems.of(ErrorCode.INVALID_PARAMETER, ex.getMessage(), List.of(), instanceOf(request)));
    }

    /** A bug: log it with the stack trace, tell the client nothing about the internals. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return respond(problems.of(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred",
                List.of(), instanceOf(request)));
    }

    /**
     * Errors Spring MVC raises itself (404 unknown path, 405, 415, unreadable JSON ...) already come as
     * a ProblemDetail; give them a code from their status and the same errors[] member.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        // super builds the ProblemDetail body when it is null, so add the members after it
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problems.complete(problem, ErrorCode.forStatus(statusCode.value()), List.of());
        }
        return response;
    }

    private ProblemDetail validationFailed(List<ApiErrorDetail> errors, URI instance) {
        return problems.of(ErrorCode.VALIDATION_FAILED, "The request did not pass validation", errors, instance);
    }

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    static URI instanceOf(WebRequest request) {
        return URI.create(((ServletWebRequest) request).getRequest().getRequestURI());
    }

    static URI instanceOf(HttpServletRequest request) {
        return URI.create(request.getRequestURI());
    }
}
