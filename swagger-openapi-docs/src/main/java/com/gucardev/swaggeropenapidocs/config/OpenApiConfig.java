package com.gucardev.swaggeropenapidocs.config;

import com.gucardev.swaggeropenapidocs.error.ProblemResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    // ProblemResponse is not returned by any controller method, so springdoc would not find it;
    // the error responses written by ErrorResponsesCustomizer refer to it.
    @Bean
    OpenApiCustomizer problemSchema() {
        return openApi -> ModelConverters.getInstance().readAll(ProblemResponse.class)
                .forEach((name, schema) -> openApi.getComponents().addSchemas(name, schema));
    }

    @Bean
    OpenAPI openApi(
            @Value("${spring.application.name}") String applicationName,
            @Value("${app.self-base-url}") String selfBaseUrl) {

        return new OpenAPI()
                .info(new Info()
                        .title(applicationName + " API")
                        .version("0.0.1-SNAPSHOT")
                        .description("""
                                Reference catalog of springdoc-openapi / Swagger annotations: per-field \
                                @Schema examples, named request-body @ExampleObject variants, documented \
                                response codes, and a security scheme that is documented but not enforced.
                                ### Conventions
                                - **Success** bodies are `{"data": ..., "meta": ...}`; `meta` (pagination) only on lists. \
                                Pages start at 1.
                                - **Errors** are RFC 9457 problems (`application/problem+json`) with a stable `code`, a \
                                `traceId` and, for invalid fields, `errors[]`. Rely on `code` (or `type`), not on texts.
                                - Send `X-Request-Id` to choose the request id (1-64 of `A-Z a-z 0-9 . _ -`); it comes back \
                                in the response header and as `traceId`.

                                ### Authentication
                                No endpoint here actually requires it, but a protected API would expect:

                                `Authorization: Bearer <token>`
                                """)
                        .contact(new Contact()
                                .name("Gucar Development")
                                .url("https://github.com/gurkanucar"))
                        .license(new License()
                                .name("MIT")
                                .url("https://opensource.org/licenses/MIT")))
                .servers(List.of(new Server().url(selfBaseUrl).description("Local")))
                .components(new Components()
                        .addSecuritySchemes(
                                "bearerAuth",
                                new SecurityScheme()
                                        .name("bearerAuth")
                                        .type(SecurityScheme.Type.HTTP)
                                        .in(SecurityScheme.In.HEADER)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("JWT access token (documented for reference only)")))
                .tags(List.of(new Tag()
                        .name("Products")
                        .description("Product catalog: CRUD-style endpoints written to exercise every "
                                + "common OpenAPI documentation technique")))
                .externalDocs(new ExternalDocumentation()
                        .description("Project documentation")
                        .url("https://github.com/gucardev"));
    }
}
