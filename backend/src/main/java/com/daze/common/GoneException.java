package com.daze.common;

import org.springframework.http.HttpStatus;

public class GoneException extends ApiException {

    public GoneException(String detail) {
        super(HttpStatus.GONE, detail);
    }

    public GoneException() {
        this("this is no longer available");
    }
}
