package com.gucardev.restapidesign.error;

/** Signals a 404: the requested resource does not exist. */
public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(ErrorCode code, String message) {
        super(code, message);
    }
}
