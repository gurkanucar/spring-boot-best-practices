package com.gucardev.swaggeropenapidocs.error;

// Thrown by services; GlobalExceptionHandler turns it into a problem with the code's status.
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final transient Object[] detailArgs;

    public ApiException(ErrorCode code, Object... detailArgs) {
        super(code.detail(detailArgs));
        this.code = code;
        this.detailArgs = detailArgs;
    }

    public ErrorCode code() {
        return code;
    }

    public Object[] detailArgs() {
        return detailArgs.clone();
    }
}
