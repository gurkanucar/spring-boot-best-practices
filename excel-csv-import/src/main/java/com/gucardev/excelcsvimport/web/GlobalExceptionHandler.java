package com.gucardev.excelcsvimport.web;

import com.gucardev.excelcsvimport.importing.ImportErrorCode;
import com.gucardev.excelcsvimport.importing.ImportException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Every error as RFC 9457 ProblemDetail + {@code code}; import errors add {@code errors[]} and {@code errorCount}. */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ImportException.class)
    ResponseEntity<ProblemDetail> handleImport(ImportException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(ex.code(), ex.getMessage(), request);
        if (ex.errorCount() > 0) {
            problem.setProperty("errorCount", ex.errorCount());
            problem.setProperty("errors", ex.errors());
        }
        return ResponseEntity.status(ex.code().status()).body(problem);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return ResponseEntity.internalServerError()
                .body(problem(ImportErrorCode.INTERNAL_ERROR, "An unexpected error occurred", request));
    }

    /** Errors Spring MVC raises itself (no file part, multipart size limit, 404, 405): code from the status. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            problem.setProperty("code", ImportErrorCode.forStatus(statusCode.value()).name());
        }
        return response;
    }

    private static ProblemDetail problem(ImportErrorCode code, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code.name());
        return problem;
    }
}
