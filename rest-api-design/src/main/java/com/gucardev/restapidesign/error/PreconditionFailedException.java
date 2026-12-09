package com.gucardev.restapidesign.error;

/** Signals a 412: the If-Match header didn't match the resource's current ETag. */
public class PreconditionFailedException extends ApiException {

    public PreconditionFailedException(ErrorCode code, String message) {
        super(code, message);
    }
}
