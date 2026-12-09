package com.gucardev.jsonrulesengine.web;

class BatchTooLargeException extends RuntimeException {

    BatchTooLargeException(int max) {
        super("At most " + max + " records can be evaluated in one batch");
    }
}
