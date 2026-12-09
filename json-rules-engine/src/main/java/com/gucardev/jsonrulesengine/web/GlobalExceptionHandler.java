package com.gucardev.jsonrulesengine.web;

import com.gucardev.jsonrulesengine.rules.RuleCompilationException;
import com.gucardev.jsonrulesengine.rules.RuleEvaluationException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Map;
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

/** Every error as RFC 9457 ProblemDetail + {@code code}, and {@code errors[]} where there are several. */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RuleCompilationException.class)
    ResponseEntity<ProblemDetail> handleInvalidRule(RuleCompilationException ex, HttpServletRequest request) {
        return respond(RulesErrorCode.RULE_INVALID, ex.getMessage(), ex.errors(), request.getRequestURI());
    }

    @ExceptionHandler(RuleEvaluationException.class)
    ResponseEntity<ProblemDetail> handleEvaluation(RuleEvaluationException ex, HttpServletRequest request) {
        return respond(RulesErrorCode.EVALUATION_FAILED, "The rule could not be evaluated for this data",
                List.of(Map.of("code", ex.code(), "message", ex.getMessage())), request.getRequestURI());
    }

    @ExceptionHandler(BatchTooLargeException.class)
    ResponseEntity<ProblemDetail> handleBatchTooLarge(BatchTooLargeException ex, HttpServletRequest request) {
        return respond(RulesErrorCode.BATCH_TOO_LARGE, ex.getMessage(), List.of(), request.getRequestURI());
    }

    /** Bean Validation on the request body: {@code rule} and {@code records} are required. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "code", String.valueOf(e.getCode()),
                        "message", String.valueOf(e.getDefaultMessage())))
                .toList();
        String uri = ((ServletWebRequest) request).getRequest().getRequestURI();
        return ResponseEntity.badRequest().body(problem(RulesErrorCode.VALIDATION_FAILED,
                "The request did not pass validation", errors, uri));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return respond(RulesErrorCode.INTERNAL_ERROR, "An unexpected error occurred", List.of(),
                request.getRequestURI());
    }

    /** Errors Spring MVC raises itself (unreadable JSON, 404, 405...): code from the status. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", RulesErrorCode.forStatus(statusCode.value()).name());
        }
        return response;
    }

    private static ResponseEntity<ProblemDetail> respond(RulesErrorCode code, String detail, List<?> errors,
                                                         String uri) {
        return ResponseEntity.status(code.status()).body(problem(code, detail, errors, uri));
    }

    private static ProblemDetail problem(RulesErrorCode code, String detail, List<?> errors, String uri) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setInstance(URI.create(uri));
        problem.setProperty("code", code.name());
        if (!errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return problem;
    }
}
