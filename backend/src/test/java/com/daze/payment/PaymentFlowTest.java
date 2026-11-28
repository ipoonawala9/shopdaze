package com.daze.payment;

import static com.daze.support.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.email.LoggingEmailSender;
import com.daze.inventory.InventoryService;
import com.daze.support.Checkouts;
import com.daze.support.TestClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PaymentFlowTest extends PaymentTestSupport {

    @Autowired LoggingEmailSender emails;
    @Autowired InventoryService inventory;

    private int soldCount(String slug) {
        return jdbc.sql("select sold_count from products where slug = ?").param(slug).query(Integer.class).single();
    }

    @Test
    void verifyMarksPaidDecrementsStockClearsCart() throws Exception {
        TestClient c = verified();
        int sold = soldCount("avocado-set");
        var placed = Checkouts.place(c, json, "avocado-set", "M", 2);
        verify(c, placed.number(), placed.razorpayOrderId(), newPaymentId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(placed.number()))
                .andExpect(jsonPath("$.status").value("PAID"));
        assertThat(orderStatus(placed.number())).isEqualTo("PAID");
        assertThat(stock(jdbc, "avocado-set", "M")).isEqualTo(8);
        assertThat(inventory.available(List.of(variant(jdbc, "avocado-set", "M")))).containsValue(8);
        assertThat(soldCount("avocado-set")).isEqualTo(sold + 2);
        c.get("/api/account/cart").andExpect(jsonPath("$.count").value(0));
        assertThat(emails.count(Checkouts.email(c, json), "is confirmed")).isEqualTo(1);
    }

    @Test
    void badSignature400AndNotPaid() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "S", 1);
        c.post("/api/account/checkout/" + placed.number() + "/verify", Map.of("razorpayOrderId", placed.razorpayOrderId(),
                        "razorpayPaymentId", "pay_FAKE", "razorpaySignature", "deadbeef"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("we couldn't confirm that payment — if you were charged, it will be refunded automatically"));
        assertThat(orderStatus(placed.number())).isEqualTo("PENDING_PAYMENT");
    }

    @Test
    void mismatchedRazorpayOrderId400() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "L", 1);
        verify(c, placed.number(), "order_SOMEONE_ELSE", newPaymentId()).andExpect(status().isBadRequest());
    }

    @Test
    void verifyOthersOrder404() throws Exception {
        var placed = Checkouts.place(verified(), json, "avocado-set", "XS", 1);
        verify(verified(), placed.number(), placed.razorpayOrderId(), newPaymentId()).andExpect(status().isNotFound());
    }

    @Test
    void paidExactlyOnceWhicheverArrivesFirst() throws Exception {
        // A: browser callback, then webhook
        TestClient a = verified();
        var pa = Checkouts.place(a, json, "lemonade-set", "M", 2);
        String payA = newPaymentId();
        verify(a, pa.number(), pa.razorpayOrderId(), payA).andExpect(status().isOk());
        webhook(paymentEvent("payment.captured", payA, pa.razorpayOrderId(), pa.amount()), "evt_" + payA).andExpect(status().isOk());
        // B: webhook, then browser callback
        TestClient b = verified();
        var pb = Checkouts.place(b, json, "lemonade-set", "M", 2);
        String payB = newPaymentId();
        webhook(paymentEvent("payment.captured", payB, pb.razorpayOrderId(), pb.amount()), "evt_" + payB).andExpect(status().isOk());
        verify(b, pb.number(), pb.razorpayOrderId(), payB).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        assertThat(orderStatus(pa.number())).isEqualTo("PAID");
        assertThat(orderStatus(pb.number())).isEqualTo("PAID");
        assertThat(stock(jdbc, "lemonade-set", "M")).isEqualTo(6); // 10 - 2 - 2, each decremented once
        assertThat(emails.count(Checkouts.email(a, json), "is confirmed")).isEqualTo(1);
        assertThat(emails.count(Checkouts.email(b, json), "is confirmed")).isEqualTo(1);
        assertThat(jdbc.sql("select status from payments where razorpay_payment_id = ?").param(payA).query(String.class).single()).isEqualTo("CAPTURED");
        assertThat(jdbc.sql("select status from payments where razorpay_payment_id = ?").param(payB).query(String.class).single()).isEqualTo("CAPTURED");
    }

    @Test
    void secondPaymentForPaidOrderIsRefunded() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "vanilla-latte-mini-dress", "M", 1);
        verify(c, placed.number(), placed.razorpayOrderId(), newPaymentId()).andExpect(status().isOk());
        String second = newPaymentId();
        webhook(paymentEvent("payment.captured", second, placed.razorpayOrderId(), placed.amount()), "evt_" + second).andExpect(status().isOk());
        assertThat(razorpay.refundedPayments).contains(second);
        assertThat(orderStatus(placed.number())).isEqualTo("PAID");
        assertThat(stock(jdbc, "vanilla-latte-mini-dress", "M")).isEqualTo(9);
    }

    @Test
    void latePaymentWithStockStillFreeIsAccepted() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "rosie-sip-mini-dress", "S", 1);
        clock.advance(Duration.ofMinutes(16));
        verify(c, placed.number(), placed.razorpayOrderId(), newPaymentId()).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(stock(jdbc, "rosie-sip-mini-dress", "S")).isEqualTo(9);
    }

    @Test
    void latePaymentWithStockGoneIsRefunded() throws Exception {
        jdbc.sql("update product_variants set stock = 2 where id = ?").param(variant(jdbc, "pina-colada-pants", "S")).update();
        TestClient late = verified();
        var placed = Checkouts.place(late, json, "pina-colada-pants", "S", 2);
        clock.advance(Duration.ofMinutes(16));                                   // our hold lapses
        Checkouts.place(verified(), json, "pina-colada-pants", "S", 2);         // someone else holds both units
        String pay = newPaymentId();
        verify(late, placed.number(), placed.razorpayOrderId(), pay).andExpect(jsonPath("$.status").value("REFUNDED"));
        assertThat(razorpay.refundedPayments).contains(pay);
        assertThat(orderStatus(placed.number())).isEqualTo("REFUNDED");
        assertThat(jdbc.sql("select amount_paise from refunds where razorpay_payment_id = ?").param(pay).query(Long.class).single())
                .isEqualTo(placed.amount());
        assertThat(stock(jdbc, "pina-colada-pants", "S")).isEqualTo(2);
        assertThat(emails.count(Checkouts.email(late, json), "refunded")).isEqualTo(1);
    }

    @Test
    void failedRefundIsRetriedByTheNextWebhookDelivery() throws Exception {
        jdbc.sql("update product_variants set stock = 1 where id = ?").param(variant(jdbc, "vanilla-latte-mini-dress", "XS")).update();
        TestClient late = verified();
        var placed = Checkouts.place(late, json, "vanilla-latte-mini-dress", "XS", 1);
        clock.advance(Duration.ofMinutes(16));
        Checkouts.place(verified(), json, "vanilla-latte-mini-dress", "XS", 1);
        String pay = newPaymentId();
        String body = paymentEvent("payment.captured", pay, placed.razorpayOrderId(), placed.amount());
        razorpay.failNext.set(true);
        webhook(body, "evt_" + pay).andExpect(status().isInternalServerError());
        assertThat(orderStatus(placed.number())).isEqualTo("NEEDS_ATTENTION");
        assertThat(jdbc.sql("select status from refunds where razorpay_payment_id = ?").param(pay).query(String.class).single()).isEqualTo("PENDING");
        webhook(body, "evt_" + pay).andExpect(status().isOk()); // Razorpay redelivers
        assertThat(orderStatus(placed.number())).isEqualTo("REFUNDED");
        assertThat(jdbc.sql("select status from refunds where razorpay_payment_id = ?").param(pay).query(String.class).single()).isEqualTo("SUCCEEDED");
        assertThat(emails.count(Checkouts.email(late, json), "refunded")).isEqualTo(1);
    }

    @Test
    void duplicatePaymentIsRefundedExactlyOnce() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "lemonade-set", "L", 1);
        Checkouts.pay(c, placed);
        String second = newPaymentId();
        int before = razorpay.refundedPayments.size();
        webhook(paymentEvent("payment.captured", second, placed.razorpayOrderId(), placed.amount()), "evt_cap_" + second).andExpect(status().isOk());
        webhook(paymentEvent("order.paid", second, placed.razorpayOrderId(), placed.amount()), "evt_paid_" + second).andExpect(status().isOk());
        assertThat(razorpay.refundedPayments.size() - before).isEqualTo(1);
        assertThat(orderStatus(placed.number())).isEqualTo("PAID");
    }

    @Test
    void paymentOnlyRemovesTheOrderedItemsFromTheBag() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "pina-colada-pants", "M", 1);
        c.put("/api/account/cart", Map.of("items", List.of(Map.of("slug", "pina-colada-pants", "size", "M", "qty", 1),
                Map.of("slug", "cherry-berry-top", "size", "XS", "qty", 1)))).andExpect(status().isOk());
        String pay = newPaymentId();
        webhook(paymentEvent("payment.captured", pay, placed.razorpayOrderId(), placed.amount()), "evt_" + pay).andExpect(status().isOk());
        c.get("/api/account/cart").andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].slug").value("cherry-berry-top"));
    }

    @Test
    void amountMismatchNeedsAttention() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "cherry-berry-top", "M", 1);
        String pay = newPaymentId();
        webhook(paymentEvent("payment.captured", pay, placed.razorpayOrderId(), placed.amount() - 100), "evt_" + pay)
                .andExpect(status().isOk());
        assertThat(orderStatus(placed.number())).isEqualTo("NEEDS_ATTENTION");
        assertThat(stock(jdbc, "cherry-berry-top", "M")).isEqualTo(10);
    }

    @Test
    void refundFailureLeavesNeedsAttention() throws Exception {
        jdbc.sql("update product_variants set stock = 1 where id = ?").param(variant(jdbc, "avocado-set", "XS")).update();
        TestClient late = verified();
        var placed = Checkouts.place(late, json, "avocado-set", "XS", 1);
        clock.advance(Duration.ofMinutes(16));
        Checkouts.place(verified(), json, "avocado-set", "XS", 1);
        razorpay.failNext.set(true);
        String pay = newPaymentId();
        verify(late, placed.number(), placed.razorpayOrderId(), pay).andExpect(status().isOk());
        assertThat(orderStatus(placed.number())).isEqualTo("NEEDS_ATTENTION");
        // The refund is owed and recorded as PENDING, so the next delivery retries it.
        assertThat(jdbc.sql("select status from refunds where razorpay_payment_id = ?").param(pay).query(String.class).single()).isEqualTo("PENDING");
    }
}
