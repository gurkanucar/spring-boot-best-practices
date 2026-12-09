package com.gucardev.swaggeropenapidocs.error;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// The error codes an operation can return, besides MALFORMED_REQUEST and INTERNAL_ERROR, which
// every operation can. ErrorResponsesCustomizer turns them into documented responses.
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrorCodes {

    ErrorCode[] value();
}
