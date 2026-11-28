package com.daze.payment;

import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** End-to-end tests only (profile "e2e"): stands in for Razorpay so browser tests never call the real API. */
@Profile("e2e")
@Primary
@Component
public class E2eRazorpayClient implements RazorpayClient {

    @Override
    public RazorpayOrderRef createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        return new RazorpayOrderRef("order_E2E" + UUID.randomUUID().toString().replace("-", "").substring(0, 10), amountPaise);
    }

    @Override
    public RazorpayRefundRef refund(String paymentId, long amountPaise, String reason) {
        return new RazorpayRefundRef("rfnd_E2E" + UUID.randomUUID().toString().replace("-", "").substring(0, 10));
    }
}
