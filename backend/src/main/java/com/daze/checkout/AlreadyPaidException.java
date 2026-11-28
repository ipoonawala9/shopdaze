package com.daze.checkout;

import com.daze.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** The order behind this checkout attempt is already paid (or refunded); the client should show it, not charge again. */
public class AlreadyPaidException extends ApiException {

    public AlreadyPaidException(String orderNumber, String status) {
        super(HttpStatus.CONFLICT, "this order is already paid", Map.of("code", "ALREADY_PAID", "orderNumber", orderNumber, "status", status));
    }
}
