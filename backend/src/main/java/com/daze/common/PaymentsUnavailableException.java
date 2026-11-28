package com.daze.common;

import org.springframework.http.HttpStatus;

public class PaymentsUnavailableException extends ApiException {

    public PaymentsUnavailableException(String detail) {
        super(HttpStatus.SERVICE_UNAVAILABLE, detail);
    }

    public PaymentsUnavailableException() {
        this("payments are temporarily unavailable — please try again shortly");
    }
}
