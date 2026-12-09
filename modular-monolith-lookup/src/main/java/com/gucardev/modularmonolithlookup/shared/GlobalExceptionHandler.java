package com.gucardev.modularmonolithlookup.shared;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Every error of every module as RFC 9457 ProblemDetail + {@code code} + {@code errors[]}. */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        return respond(problem(ex.code(), ex.getMessage(), ex.errors(), request.getRequestURI()));
    }

    /** @Valid @RequestBody: field code = the constraint's name ({@code NotBlank}, {@code Pattern} ...). */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldProblem(e.getField(), e.getCode(), e.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(invalid(errors, request));
    }

    /** Constraints on @RequestParam / @PathVariable ({@code size=500}). */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> result.getResolvableErrors().forEach(error -> {
            String[] codes = error.getCodes();
            errors.add(new FieldProblem(result.getMethodParameter().getParameterName(),
                    codes == null || codes.length == 0 ? "Invalid" : codes[codes.length - 1],
                    error.getDefaultMessage()));
        }));
        return ResponseEntity.badRequest().body(invalid(errors, request));
    }

    /**
     * Two writers read the same version of a row; the second one's {@code UPDATE ... WHERE version = ?} matches
     * nothing. Nothing was lost - the request may be retried after reading the current state.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleConcurrentModification(OptimisticLockingFailureException ex,
                                                               HttpServletRequest request) {
        return respond(problem(CommonErrorCode.CONCURRENT_MODIFICATION,
                "Someone else changed this at the same time; read it again and retry", List.of(),
                request.getRequestURI()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return respond(problem(CommonErrorCode.INTERNAL_ERROR, "An unexpected error occurred", List.of(),
                request.getRequestURI()));
    }

    /** Errors Spring MVC raises itself (404, 405, 415, unreadable JSON): same members, code from the status. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", CommonErrorCode.forStatus(statusCode.value()).name());
            problem.setProperty("errors", List.of());
        }
        return response;
    }

    private static ProblemDetail invalid(List<FieldProblem> errors, WebRequest request) {
        return problem(CommonErrorCode.VALIDATION_FAILED, "The request did not pass validation", errors,
                ((ServletWebRequest) request).getRequest().getRequestURI());
    }

    private static ProblemDetail problem(ErrorCode code, String detail, List<FieldProblem> errors, String path) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.status().getReasonPhrase());
        problem.setInstance(URI.create(path));
        problem.setProperty("code", code.name());
        problem.setProperty("errors", errors);
        return problem;
    }

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }
}
