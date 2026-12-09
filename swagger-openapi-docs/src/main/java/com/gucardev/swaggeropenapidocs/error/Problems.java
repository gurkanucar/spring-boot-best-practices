package com.gucardev.swaggeropenapidocs.error;

import com.gucardev.swaggeropenapidocs.error.ProblemResponse.FieldErrorItem;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

// Builds the one error body this API returns, for GlobalExceptionHandler and ProblemErrorController.
final class Problems {

    private Problems() {
    }

    static ResponseEntity<Object> of(ErrorCode code, String detail, List<FieldErrorItem> errors, HttpHeaders headers,
                                     HttpServletRequest request, String path) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setType(URI.create(code.type()));
        problem.setTitle(code.title());
        problem.setInstance(URI.create(path));
        problem.setProperty("code", code.name());
        problem.setProperty("traceId", RequestIdFilter.requestId(request));
        if (!errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.putAll(headers);
        responseHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return ResponseEntity.status(code.status()).headers(responseHeaders).body(problem);
    }
}
