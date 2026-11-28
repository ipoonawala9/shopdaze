package com.daze.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.email.LoggingEmailSender;
import com.daze.support.Checkouts;
import com.daze.support.TestClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class RazorpayWebhookTest extends PaymentTestSupport {

    @Autowired LoggingEmailSender emails;

    @Test
    void forgedWebhookRejected() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
        String pay = newPaymentId();
        webhook(paymentEvent("payment.captured", pay, placed.razorpayOrderId(), placed.amount()), "evt_forged_" + pay, "0".repeat(64))
                .andExpect(status().isBadRequest());
        assertThat(orderStatus(placed.number())).isEqualTo("PENDING_PAYMENT");
        assertThat(jdbc.sql("select count(*) from webhook_events where event_id = ?").param("evt_forged_" + pay).query(Long.class).single()).isZero();
    }

    @Test
    void replayedWebhookIsIgnored() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "S", 1);
        String pay = newPaymentId();
        String body = paymentEvent("payment.captured", pay, placed.razorpayOrderId(), placed.amount());
        webhook(body, "evt_" + pay).andExpect(status().isOk());
        webhook(body, "evt_" + pay).andExpect(status().isOk());
        webhook(body, "evt_" + pay).andExpect(status().isOk());
        assertThat(orderStatus(placed.number())).isEqualTo("PAID");
        assertThat(jdbc.sql("select stock from product_variants v join products p on p.id = v.product_id where p.slug = 'avocado-set' and v.size = 'S'")
                .query(Integer.class).single()).isEqualTo(9);
        assertThat(emails.count(Checkouts.email(c, json), "is confirmed")).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from webhook_events where event_id = ? and processed_at is not null").param("evt_" + pay)
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void paymentFailedRecordedOrderStillPending() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "lemonade-set", "S", 1);
        String pay = newPaymentId();
        webhook(paymentEvent("payment.failed", pay, placed.razorpayOrderId(), placed.amount()), "evt_" + pay).andExpect(status().isOk());
        assertThat(orderStatus(placed.number())).isEqualTo("PENDING_PAYMENT");
        assertThat(jdbc.sql("select status from payments where razorpay_payment_id = ?").param(pay).query(String.class).single()).isEqualTo("FAILED");
    }

    @Test
    void unknownEventIs200() throws Exception {
        webhook("{\"entity\":\"event\",\"event\":\"refund.processed\",\"payload\":{}}", "evt_unknown_1").andExpect(status().isOk());
    }

    @Test
    void unknownOrderIs200AndIgnored() throws Exception {
        webhook(paymentEvent("payment.captured", newPaymentId(), "order_NOT_OURS", 100), "evt_unknown_order").andExpect(status().isOk());
    }

    @Test
    void oversizeBody413() throws Exception {
        String big = "{\"event\":\"x\",\"pad\":\"" + "a".repeat(70_000) + "\"}";
        webhook(big, "evt_big").andExpect(status().isPayloadTooLarge());
    }

    @Test
    void noProxySecretNeeded() throws Exception {
        String body = "{\"entity\":\"event\",\"event\":\"refund.processed\",\"payload\":{}}";
        mvc.perform(post("/api/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Razorpay-Signature", RazorpaySignatures.sign(body, "test_webhook_secret"))
                        .header("X-Razorpay-Event-Id", "evt_no_proxy"))
                .andExpect(status().isOk());
    }
}
