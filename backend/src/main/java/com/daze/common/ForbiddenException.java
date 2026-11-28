package com.daze.common;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends ApiException {

    public ForbiddenException(String detail) {
        super(HttpStatus.FORBIDDEN, detail);
    }

    public ForbiddenException() {
        this("forbidden");
    }
}
