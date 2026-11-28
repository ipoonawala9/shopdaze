package com.daze.payment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.daze.ApiTestSupport;
import com.daze.support.Fixtures;
import com.daze.support.TestBeans.FakeRazorpayClient;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

abstract class PaymentTestSupport extends ApiTestSupport {

    @Autowired FakeRazorpayClient razorpay;
    @Autowired MutableClock clock;

    @BeforeEach
    @AfterEach
    void resetState() {
        clock.reset();
        razorpay.failNext.set(false);
        Fixtures.resetInventory(jdbc);
    }

    static String checkoutSignature(String razorpayOrderId, String paymentId) {
        return RazorpaySignatures.sign(razorpayOrderId + "|" + paymentId, "test_key_secret");
    }

    ResultActions verify(TestClient c, String number, String razorpayOrderId, String paymentId) throws Exception {
        return c.post("/api/account/checkout/" + number + "/verify", Map.of("razorpayOrderId", razorpayOrderId,
                "razorpayPaymentId", paymentId, "razorpaySignature", checkoutSignature(razorpayOrderId, paymentId)));
    }

    static String paymentEvent(String event, String paymentId, String razorpayOrderId, long amount) {
        return """
                {"entity":"event","event":"%s","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,
                "currency":"INR","status":"%s","method":"upi"}}}}"""
                .formatted(event, paymentId, razorpayOrderId, amount, event.equals("payment.failed") ? "failed" : "captured");
    }

    ResultActions webhook(String body, String eventId) throws Exception {
        return webhook(body, eventId, RazorpaySignatures.sign(body, "test_webhook_secret"));
    }

    ResultActions webhook(String body, String eventId, String signature) throws Exception {
        return mvc.perform(post("/api/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8))
                .header("X-Razorpay-Signature", signature).header("X-Razorpay-Event-Id", eventId));
    }

    String orderStatus(String number) {
        return jdbc.sql("select status from orders where number = ?").param(number).query(String.class).single();
    }

    static String newPaymentId() {
        return "pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }
}
