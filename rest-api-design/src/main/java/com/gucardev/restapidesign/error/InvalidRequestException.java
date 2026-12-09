package com.gucardev.restapidesign.error;

import java.util.List;

/** A 400 found by hand-written checks (e.g. reading a merge patch), reported like Bean Validation errors. */
public class InvalidRequestException extends ApiException {

    public InvalidRequestException(List<ApiErrorDetail> errors) {
        super(ErrorCode.VALIDATION_FAILED, "The request did not pass validation", errors);
    }
}
