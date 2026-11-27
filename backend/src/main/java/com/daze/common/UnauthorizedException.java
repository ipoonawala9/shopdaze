package com.daze.common;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends ApiException {

    public UnauthorizedException(String detail) {
        super(HttpStatus.UNAUTHORIZED, detail);
    }

    public UnauthorizedException() {
        this("please log in");
    }
}
