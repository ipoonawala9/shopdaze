package com.daze.common;

import org.springframework.http.HttpStatus;

/** Base for exceptions that map to a specific HTTP status with a user-safe message. */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String detail) {
        super(detail);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
