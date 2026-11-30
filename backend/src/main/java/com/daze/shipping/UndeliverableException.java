package com.daze.shipping;

import com.daze.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** Delhivery doesn't deliver prepaid parcels to this pincode (or it's under embargo). */
public class UndeliverableException extends ApiException {

    public UndeliverableException(String pincode) {
        super(HttpStatus.CONFLICT, "we can't deliver to " + pincode + " yet — try another pincode",
                Map.of("code", "UNDELIVERABLE", "pincode", pincode));
    }
}
