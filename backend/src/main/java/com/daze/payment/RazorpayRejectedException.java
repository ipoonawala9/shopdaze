package com.daze.payment;

import com.daze.common.PaymentsUnavailableException;
import com.daze.common.TextSanitizer;
import org.springframework.http.HttpStatus;

/**
 * Razorpay answered a refund with a 4xx: it refused, so no refund was made. The detail is Razorpay's own
 * {@code error.description}, cleaned and cut to 200 characters. It extends {@link PaymentsUnavailableException} so callers
 * that only care whether the refund happened (Plan 2's automatic refunds) treat it like any other failure.
 */
public class RazorpayRejectedException extends PaymentsUnavailableException {

    static final String FALLBACK = "razorpay refused the refund";
    private static final int MAX = 200;

    public RazorpayRejectedException(String description) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, clean(description));
    }

    private static String clean(String description) {
        String s = TextSanitizer.cleanName(description == null ? null : description.replaceAll("\\s+", " "));
        if (s.isEmpty()) {
            return FALLBACK;
        }
        return s.codePointCount(0, s.length()) > MAX ? s.substring(0, s.offsetByCodePoints(0, MAX)) : s;
    }
}
