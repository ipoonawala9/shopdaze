package com.daze.shipping;

import com.daze.common.ApiException;
import org.springframework.http.HttpStatus;

/** Delhivery isn't connected, unreachable, or answered with something we can't read. */
public class ShippingUnavailableException extends ApiException {

    public ShippingUnavailableException(String detail) {
        super(HttpStatus.SERVICE_UNAVAILABLE, detail);
    }

    public ShippingUnavailableException() {
        this("our delivery partner isn't reachable right now — try again shortly");
    }
}
