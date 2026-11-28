package com.daze.common;

import org.springframework.http.HttpStatus;

/** Base for exceptions that map to a specific HTTP status with a user-safe message. */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final java.util.Map<String, Object> properties;

    protected ApiException(HttpStatus status, String detail) {
        this(status, detail, java.util.Map.of());
    }

    /** Extra problem-detail fields for the client (e.g. the bag that needs attention). */
    protected ApiException(HttpStatus status, String detail, java.util.Map<String, Object> properties) {
        super(detail);
        this.status = status;
        this.properties = java.util.Map.copyOf(properties);
    }

    public java.util.Map<String, Object> properties() {
        return properties;
    }

    public HttpStatus status() {
        return status;
    }
}
