package com.gucardev.validation.config;

import com.fasterxml.jackson.annotation.Nulls;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A {@code null} inside a list or map ({@code "contacts": [{...}, null]}) is refused while reading the
 * JSON, instead of reaching the code as a silent null element (an NPE or a half-saved list later).
 * {@code @Valid} on {@code List<@Valid ContactRequest>} does not catch it: there is nothing to cascade
 * into. A {@code null} list itself is not affected and still meets {@code @NotEmpty}/{@code @NotNull}.
 * This customizes the application's mapper, which in this demo is only used for HTTP bodies.
 */
@Configuration
public class JacksonConfig {

    @Bean
    JsonMapperBuilderCustomizer contentNullsFail() {
        return builder -> builder.changeDefaultNullHandling(nulls -> nulls.withContentNulls(Nulls.FAIL));
    }
}
