package com.daze.payment;

import com.daze.common.NotFoundException;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * End-to-end tests only (profile "e2e"): produces a correctly signed Razorpay success for an order,
 * so browser tests can pay without the real Razorpay modal. Never active in production.
 */
@Profile("e2e")
@RestController
public class TestPaymentController {

    private final JdbcClient jdbc;
    private final RazorpayProperties keys;

    public TestPaymentController(JdbcClient jdbc, RazorpayProperties keys) {
        this.jdbc = jdbc;
        this.keys = keys;
    }

    @PostMapping("/api/test/payments/{number}/simulate")
    Map<String, String> simulate(@PathVariable String number) {
        String razorpayOrderId = jdbc.sql("select razorpay_order_id from orders where number = :n").param("n", number)
                .query(String.class).optional().orElseThrow(NotFoundException::new);
        String paymentId = "pay_E2E" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return Map.of("razorpayOrderId", razorpayOrderId, "razorpayPaymentId", paymentId,
                "razorpaySignature", RazorpaySignatures.sign(razorpayOrderId + "|" + paymentId, keys.keySecret()));
    }
}
