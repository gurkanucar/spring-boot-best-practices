package com.gucardev.modularmonolithlookup.shared;

import org.springframework.http.HttpStatus;

/** Implemented by each module's own enum of error codes; the name is what clients branch on. */
public interface ErrorCode {

    String name();

    HttpStatus status();
}
