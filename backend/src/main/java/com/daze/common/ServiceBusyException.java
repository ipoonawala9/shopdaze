package com.daze.common;

import org.springframework.http.HttpStatus;

/** The server is at capacity for expensive work; the client should retry shortly (503). */
public class ServiceBusyException extends ApiException {

    public ServiceBusyException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "we're a little busy right now — please try again in a moment");
    }
}
