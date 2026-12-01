package com.daze.common;

import org.springframework.http.HttpStatus;

/** A feature that isn't set up (or is down) right now: 503 with a message safe to show. */
public class UnavailableException extends ApiException {

    public UnavailableException(String detail) {
        super(HttpStatus.SERVICE_UNAVAILABLE, detail);
    }
}
