package com.gucardev.restapidesign.error;

/** Signals a 409: the request conflicts with the resource's current state. */
public class ConflictException extends ApiException {

    public ConflictException(ErrorCode code, String message) {
        super(code, message);
    }
}
