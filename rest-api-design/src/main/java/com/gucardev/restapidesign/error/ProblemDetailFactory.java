package com.gucardev.restapidesign.error;

import com.gucardev.restapidesign.config.RequestIdFilter;
import java.net.URI;
import java.util.List;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Builds every error response in one shape: ProblemDetail + code + traceId + errors[]. */
@Component
public class ProblemDetailFactory {

    public ProblemDetail of(ErrorCode code, String detail, List<ApiErrorDetail> errors, URI instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.title());
        problem.setInstance(instance);
        return complete(problem, code, errors);
    }

    /** Adds the members this API promises on every problem to one Spring MVC already built. */
    public ProblemDetail complete(ProblemDetail problem, ErrorCode code, List<ApiErrorDetail> errors) {
        problem.setProperty("code", code.name());
        problem.setProperty("errors", errors == null ? List.of() : errors);
        // the same id as the X-Request-Id response header and the log lines of this request
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            problem.setProperty("traceId", RequestIdFilter.requestId(attributes.getRequest()));
        }
        return problem;
    }
}
