package com.gucardev.modularmonolithlookup.lookup.internal;

import com.gucardev.modularmonolithlookup.shared.ErrorCode;
import org.springframework.http.HttpStatus;

public enum LookupErrorCode implements ErrorCode {
    LOOKUP_NOT_FOUND(HttpStatus.NOT_FOUND),
    LOOKUP_CODE_TAKEN(HttpStatus.CONFLICT),
    /** A child lookup points at it. */
    LOOKUP_IN_USE(HttpStatus.CONFLICT),
    /** It still has items (items are never deleted, so this is final). */
    LOOKUP_NOT_EMPTY(HttpStatus.CONFLICT),
    /** The new attribute schema does not fit some existing items. */
    SCHEMA_DOES_NOT_FIT(HttpStatus.UNPROCESSABLE_CONTENT),
    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND),
    ITEM_VALUE_TAKEN(HttpStatus.CONFLICT);

    private final HttpStatus status;

    LookupErrorCode(HttpStatus status) {
        this.status = status;
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
