package com.gucardev.swaggeropenapidocs.api;

// The catalogue of notices - messages on a successful response that the client cannot know on
// its own. Like ErrorCode: the code is the contract (clients may use it as an i18n key), the
// message is a default text for people.
public enum NoticeCode {
    STOCK_LOW(Notice.Level.WARNING, "Only %s units of %s are in stock.");

    private final Notice.Level level;
    private final String message;

    NoticeCode(Notice.Level level, String message) {
        this.level = level;
        this.message = message;
    }

    public Notice.Level level() {
        return level;
    }

    public String message(Object... args) {
        return String.format(message, args);
    }
}
