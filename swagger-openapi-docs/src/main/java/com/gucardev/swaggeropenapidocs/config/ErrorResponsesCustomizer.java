package com.gucardev.swaggeropenapidocs.config;

import com.gucardev.swaggeropenapidocs.error.ApiErrorCodes;
import com.gucardev.swaggeropenapidocs.error.ErrorCode;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;

// Writes every operation's 4xx/5xx responses from the ErrorCode catalogue: one response per
// status, the ProblemResponse schema, and one example per code. Controllers only name the codes
// (@ApiErrorCodes), so the document cannot drift from the catalogue the handler uses.
@Component
public class ErrorResponsesCustomizer implements OperationCustomizer {

    static final String PROBLEM_JSON = "application/problem+json";
    private static final String PROBLEM_REF = "#/components/schemas/ProblemResponse";
    private static final List<ErrorCode> COMMON = List.of(ErrorCode.MALFORMED_REQUEST, ErrorCode.INTERNAL_ERROR);

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        List<ErrorCode> codes = new ArrayList<>();
        ApiErrorCodes declared = handlerMethod.getMethodAnnotation(ApiErrorCodes.class);
        if (declared != null) {
            codes.addAll(List.of(declared.value()));
        }
        COMMON.stream().filter(c -> !codes.contains(c)).forEach(codes::add);

        Map<Integer, List<ErrorCode>> byStatus = new TreeMap<>();
        codes.forEach(c -> byStatus.computeIfAbsent(c.status().value(), s -> new ArrayList<>()).add(c));

        ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
        String path = path(handlerMethod);
        byStatus.forEach((status, group) -> {
            MediaType problem = new MediaType().schema(new Schema<>().$ref(PROBLEM_REF));
            group.forEach(code -> problem.addExamples(code.name(),
                    new Example().summary(code.title()).value(example(code, path))));
            String description = String.join("; ", group.stream().map(c -> c.name() + ": " + c.title()).toList());
            responses.addApiResponse(String.valueOf(status),
                    new ApiResponse().description(description).content(new Content().addMediaType(PROBLEM_JSON, problem)));
        });
        operation.setResponses(responses);
        return operation;
    }

    private static Map<String, Object> example(ErrorCode code, String path) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("type", code.type());
        value.put("title", code.title());
        value.put("status", code.status().value());
        value.put("detail", code.detail().replace("%s", "42"));
        value.put("instance", path);
        value.put("code", code.name());
        value.put("traceId", "3f6c2a1e-8b4d-4f7a-9c2e-1d5b6a7c8e90");
        if (code == ErrorCode.VALIDATION_FAILED) {
            value.put("errors", List.of(Map.of("field", "price", "code", "OUT_OF_RANGE",
                    "message", "must be greater than 0")));
        }
        return value;
    }

    // The operation's path as an example instance, e.g. /api/products/{id}.
    private static String path(HandlerMethod handlerMethod) {
        return first(AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), RequestMapping.class))
                + first(AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), RequestMapping.class));
    }

    private static String first(RequestMapping mapping) {
        return mapping == null || mapping.path().length == 0 ? "" : mapping.path()[0];
    }
}
