package com.gucardev.swaggeropenapidocs.api;

import io.swagger.v3.oas.annotations.media.Schema;

// meta.notice: at most one warning or info message on a successful response, for something the
// client cannot know on its own (e.g. "only 2 left in stock"). Not for errors (those are 4xx/5xx
// problems) and not for UI text the client can write itself ("Product created").
@Schema(name = "Notice", description = "One message about a successful response that the client cannot know on its own")
public record Notice(
        @Schema(description = "Stable code; clients may use it as an i18n key", example = "STOCK_LOW") String code,
        @Schema(description = "How to show it", example = "WARNING") Level level,
        @Schema(description = "Default text for people", example = "Only 2 units of SKU-0042 are in stock.")
                String message,
        @Schema(description = "Path of the field it is about; optional", example = "stock") String field) {

    // When several apply, the server sends the most important one: WARNING before INFO.
    public enum Level {
        INFO,
        WARNING,
        SUCCESS
    }

    public static Notice of(NoticeCode code, String field, Object... args) {
        return new Notice(code.name(), code.level(), code.message(args), field);
    }
}
