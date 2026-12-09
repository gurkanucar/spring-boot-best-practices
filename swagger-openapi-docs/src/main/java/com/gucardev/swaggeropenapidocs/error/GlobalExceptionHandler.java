package com.gucardev.swaggeropenapidocs.error;

import com.gucardev.swaggeropenapidocs.error.ProblemResponse.FieldErrorItem;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

// The one place exceptions become responses: every error, ours or Spring MVC's, goes out as an
// RFC 9457 problem (application/problem+json) built from the ErrorCode catalogue, with the
// request id as traceId and, for invalid fields, errors[].
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler
    ResponseEntity<Object> handleApiException(ApiException e, HttpServletRequest request) {
        return problem(e.code(), e.code().detail(e.detailArgs()), List.of(), HttpHeaders.EMPTY, request);
    }

    // Never put the exception's message in the response: it may carry internals.
    @ExceptionHandler
    ResponseEntity<Object> handleUnexpected(Exception e, HttpServletRequest request) {
        // Tomcat could not decode the query string (e.g. ?x=%zz): the client's fault
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof InvalidParameterException) {
                return problem(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.detail(), List.of(),
                        HttpHeaders.EMPTY, request);
            }
        }
        log.error("Unexpected error [requestId={}] {} {}", RequestIdFilter.requestId(request), request.getMethod(),
                request.getRequestURI(), e);
        return problem(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.detail(), List.of(), HttpHeaders.EMPTY,
                request);
    }

    // @Valid on a body or a @ParameterObject. A value that could not even be converted
    // (?page=abc) is a malformed request (400), not a validation failure (422).
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorItem> typeErrors = new ArrayList<>();
        List<FieldErrorItem> errors = new ArrayList<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            if (fe.isBindingFailure()) {
                typeErrors.add(new FieldErrorItem(fe.getField(), FieldErrorCodes.INVALID_TYPE,
                        "Value has the wrong type"));
            } else {
                errors.add(new FieldErrorItem(fe.getField(),
                        FieldErrorCodes.of(fe.getCode(), fe.getRejectedValue(), sizeMin(fe.getArguments())),
                        fe.getDefaultMessage()));
            }
        }
        if (!typeErrors.isEmpty()) {
            return problem(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.detail(), typeErrors,
                    HttpHeaders.EMPTY, servlet(request));
        }
        return problem(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.detail(), errors, HttpHeaders.EMPTY,
                servlet(request));
    }

    // Constraints placed directly on controller parameters (e.g. @Min on a @RequestParam).
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorItem> errors = new ArrayList<>();
        for (ParameterValidationResult result : e.getParameterValidationResults()) {
            String field = result.getMethodParameter().getParameterName();
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                String[] codes = error.getCodes();
                String constraint = codes == null || codes.length == 0 ? null : codes[codes.length - 1];
                errors.add(new FieldErrorItem(field,
                        FieldErrorCodes.of(constraint, result.getArgument(), sizeMin(error.getArguments())),
                        error.getDefaultMessage()));
            }
        }
        return problem(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.detail(), errors, HttpHeaders.EMPTY,
                servlet(request));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return problem(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.detail(), List.of(),
                HttpHeaders.EMPTY, servlet(request));
    }

    // A path variable or request parameter of the wrong type, e.g. /api/products/abc.
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException e, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String field = e.getPropertyName() == null ? "value" : e.getPropertyName();
        return problem(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.detail(),
                List.of(new FieldErrorItem(field, FieldErrorCodes.INVALID_TYPE, "Value has the wrong type")),
                HttpHeaders.EMPTY, servlet(request));
    }

    // Every other Spring MVC error (unknown route, wrong method, unsupported media type, too large...):
    // mapped by status, response headers such as Allow kept.
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ErrorCode code = ErrorCode.forStatus(status.value());
        if (code == ErrorCode.INTERNAL_ERROR) {
            log.error("Unmapped Spring MVC error with status {}", status, e);
        }
        return problem(code, code.detail(), List.of(), headers, servlet(request));
    }

    private ResponseEntity<Object> problem(ErrorCode code, String detail, List<FieldErrorItem> errors,
            HttpHeaders headers, HttpServletRequest request) {
        return Problems.of(code, detail, errors, headers, request, request.getRequestURI());
    }

    // @Size's arguments are [field, max, min] (alphabetical); other constraints have no min.
    private static int sizeMin(Object[] arguments) {
        return arguments != null && arguments.length == 3 && arguments[2] instanceof Integer min ? min : 0;
    }

    private static HttpServletRequest servlet(WebRequest request) {
        return ((NativeWebRequest) request).getNativeRequest(HttpServletRequest.class);
    }
}
