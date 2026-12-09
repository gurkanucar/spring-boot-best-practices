package com.gucardev.emqxlogtomqtt.device;

import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceAlreadyExistsException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceNotFoundException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.InvalidDeviceIdException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class DeviceExceptionHandler {

    @ExceptionHandler(InvalidDeviceIdException.class)
    ProblemDetail invalid(InvalidDeviceIdException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(DeviceAlreadyExistsException.class)
    ProblemDetail duplicate(DeviceAlreadyExistsException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(DeviceNotFoundException.class)
    ProblemDetail notFound(DeviceNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
}
