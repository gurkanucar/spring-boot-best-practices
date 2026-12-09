package com.gucardev.swaggeropenapidocs.error;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Errors that never reach a controller - thrown by a filter, sendError() from the container, a
// direct call to /error - are forwarded here by the servlet container. Replacing Spring Boot's
// default /error (timestamp/status/error/path) keeps the problem shape for those too.
@RestController
public class ProblemErrorController implements ErrorController {

    @RequestMapping("${server.error.path:/error}")
    ResponseEntity<Object> error(HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        Object path = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        // no status attribute: /error was called directly, which is not an endpoint
        ErrorCode code = status instanceof Integer s ? ErrorCode.forStatus(s) : ErrorCode.RESOURCE_NOT_FOUND;
        return Problems.of(code, code.detail(), List.of(), HttpHeaders.EMPTY, request,
                path == null ? request.getRequestURI() : path.toString());
    }
}
