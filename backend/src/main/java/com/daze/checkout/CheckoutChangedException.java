package com.daze.checkout;

import com.daze.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** The bag or delivery details changed since this checkout attempt began; the client starts a fresh attempt. */
public class CheckoutChangedException extends ApiException {

    public CheckoutChangedException() {
        super(HttpStatus.CONFLICT, "your bag or delivery details changed — please check and pay again", Map.of("code", "CHECKOUT_CHANGED"));
    }
}
