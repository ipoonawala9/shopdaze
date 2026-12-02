package com.daze.admin.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService.Actions;
import com.daze.common.ApiException;
import com.daze.common.ConflictException;
import com.daze.common.Money;
import com.daze.email.EmailMessage;
import com.daze.payment.RazorpaySignatures;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.Shipping;
import com.daze.support.TestClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class RefundServiceTest extends AdminOrdersTestSupport {

    @Autowired RefundService refunds;

    private String refundStatus(UUID id) {
        return jdbc.sql("select status from refunds where id = :id").param("id", id).query(String.class).single();
    }

    private long refundRows(String number) {
        return jdbc.sql("select count(*) from refunds r join orders o on o.id = r.order_id where o.number = :n")
                .param("n", number).query(Long.class).single();
    }

    private ApiException failure(Future<?> f) {
        try {
            f.get();
            return null;
        } catch (java.util.concurrent.ExecutionException e) {
            return e.getCause() instanceof ApiException api ? api : null;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void partialRefundKeepsStatusAndEmails() throws Exception {
        Paid p = paidOrder("avocado-set", "M", 1);
        stepUp(admin, ADMIN_PASSWORD);
        int sentInTx = emails.sentInTransaction();
        refund(p.number(), 10000, "late dispatch — goodwill", false)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountPaise").value(10000))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.kind").value("MANUAL"))
                .andExpect(jsonPath("$.reason").value("late dispatch — goodwill"))
                .andExpect(jsonPath("$.razorpayRefundId").value(org.hamcrest.Matchers.startsWith("rfnd_")));
        assertThat(orderStatus(p.number())).isEqualTo("PAID");
        assertThat(paymentStatus(p.number())).isEqualTo("AUTHORIZED");
        assertThat(razorpay.refundedAmounts).contains(10000L);
        assertThat(razorpay.refundCallsInTransaction.get()).isZero();
        assertThat(emails.sentInTransaction()).isEqualTo(sentInTx);
        JsonNode d = detail(p.number());
        assertThat(d.path("refundablePaise").asLong()).isEqualTo(p.amount() - 10000);
        assertThat(d.path("refunds").get(0).path("createdAt").isMissingNode()).isFalse();
        assertThat(emails.count(p.email(), "refunded part")).isEqualTo(1);
        assertThat(emails.count(p.email(), "we've refunded your")).isZero();
        EmailMessage m = emails.latestTo(p.email()).orElseThrow();
        assertThat(m.html()).contains("₹100", "late dispatch — goodwill", p.number());
        assertThat(m.text()).contains("₹100");
        assertThat(audits(Actions.REFUND_REQUESTED, p.number())).isEqualTo(1);
        assertThat(jdbc.sql("select created_by from refunds r join orders o on o.id = r.order_id where o.number = :n")
                .param("n", p.number()).query(UUID.class).single()).isEqualTo(actor);
    }

    @Test
    void fullRefundMarksRefundedAndRestocksWhenAsked() throws Exception {
        Paid p = paidOrder("lemonade-set", "S", 2);
        assertThat(Fixtures.stock(jdbc, "lemonade-set", "S")).isEqualTo(8);
        stepUp(admin, ADMIN_PASSWORD);
        refund(p.number(), 5000, "partial first", false).andExpect(status().isCreated());
        // restock only goes with a refund that completes the payment
        refund(p.number(), 5000, "not the rest", true).andExpect(status().isConflict());
        refund(p.number(), p.amount() - 5000, "customer cancelled before dispatch", true)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        assertThat(orderStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(paymentStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(Fixtures.stock(jdbc, "lemonade-set", "S")).isEqualTo(10);
        assertThat(emails.count(p.email(), "we've refunded your")).isEqualTo(1);
        assertThat(emails.latestTo(p.email()).orElseThrow().html()).contains("customer cancelled before dispatch");
        assertThat(detail(p.number()).path("refundablePaise").asLong()).isZero();
        refund(p.number(), 100, "again", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this order has no payment to refund"));
        // a full refund without restock leaves stock alone
        Paid q = paidOrder("lemonade-set", "S", 1);
        refund(q.number(), q.amount(), "lost in the post", false).andExpect(status().isCreated());
        assertThat(orderStatus(q.number())).isEqualTo("REFUNDED");
        assertThat(Fixtures.stock(jdbc, "lemonade-set", "S")).isEqualTo(9);
    }

    @Test
    void refundAboveRefundableIs400() throws Exception {
        Paid p = paidOrder("cherry-berry-top", "M", 1);
        stepUp(admin, ADMIN_PASSWORD);
        String expected = "you can refund between ₹1 and " + Money.format(p.amount());
        refund(p.number(), p.amount() + 1, "too much", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(expected));
        refund(p.number(), 99, "too little", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(expected));
        refund(p.number(), 1000, "no", false).andExpect(status().isBadRequest());               // reason too short
        refund(p.number(), 1000, "x".repeat(201), false).andExpect(status().isBadRequest());     // reason too long
        assertThat(refundRows(p.number())).isZero();
        assertThat(razorpay.refundCalls.get()).isZero();
        // after a partial refund the ceiling is what's left
        refund(p.number(), 20000, "goodwill", false).andExpect(status().isCreated());
        refund(p.number(), p.amount() - 20000 + 1, "too much", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("you can refund between ₹1 and " + Money.format(p.amount() - 20000)));
        refund("DZ-1", 1000, "nobody", false).andExpect(status().isNotFound());
    }

    @Test
    void secondRefundWhilePendingIs409() throws Exception {
        Paid p = paidOrder("vanilla-latte-mini-dress", "M", 1);
        stepUp(admin, ADMIN_PASSWORD);
        razorpay.failNext.set(true);
        refund(p.number(), 10000, "goodwill", false).andExpect(status().isServiceUnavailable());
        refund(p.number(), 10000, "goodwill again", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("a refund for this order is still pending — settle it first"));
        assertThat(refundRows(p.number())).isEqualTo(1);
        assertThat(razorpay.refundCalls.get()).isEqualTo(1);
    }

    @Test
    void concurrentRefundsNeverExceedThePayment() throws Exception {
        Paid p = paidOrder("pina-colada-pants", "M", 1);
        razorpay.refundDelayMs = 300;
        var pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return refunds.refund(actor, p.number(), p.amount(), "double click", false);
                }));
            }
            go.countDown();
            List<ApiException> failures = new ArrayList<>();
            for (Future<?> f : futures) {
                ApiException e = failure(f);
                if (e != null) failures.add(e);
            }
            assertThat(failures).hasSize(1);
            assertThat(failures.getFirst().status().value()).isEqualTo(409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(razorpay.refundCalls.get()).isEqualTo(1);
        assertThat(jdbc.sql("select coalesce(sum(r.amount_paise), 0) from refunds r join orders o on o.id = r.order_id where o.number = :n and r.status <> 'FAILED'")
                .param("n", p.number()).query(Long.class).single()).isEqualTo(p.amount());
    }

    private UUID pendingRefund(Paid p, long amount) throws Exception {
        stepUp(admin, ADMIN_PASSWORD);
        razorpay.failNext.set(true);
        refund(p.number(), amount, "parcel lost", false)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("razorpay didn't confirm the refund — check the Razorpay dashboard, then settle it here"));
        return jdbc.sql("select r.id from refunds r join orders o on o.id = r.order_id where o.number = :n").param("n", p.number())
                .query(UUID.class).single();
    }

    @Test
    void razorpayTimeoutLeavesPending503() throws Exception {
        Paid p = paidOrder("avocado-set", "S", 1);
        UUID id = pendingRefund(p, p.amount());
        assertThat(refundStatus(id)).isEqualTo("PENDING");
        assertThat(orderStatus(p.number())).isEqualTo("PAID");
        assertThat(emails.count(p.email(), "refunded")).isZero();
        JsonNode d = detail(p.number());
        assertThat(d.path("refunds").get(0).path("status").asString()).isEqualTo("PENDING");
        assertThat(d.path("refundablePaise").asLong()).isZero();
    }

    @Test
    void settleSucceededMarksRefunded() throws Exception {
        Paid p = paidOrder("avocado-set", "L", 1);
        UUID id = pendingRefund(p, p.amount());
        String settle = "/api/admin/refunds/" + id + "/settle";
        admin.post(settle, Map.of("outcome", "SUCCEEDED", "razorpayRefundId", "not-an-id")).andExpect(status().isBadRequest());
        admin.post(settle, Map.of("outcome", "SUCCEEDED")).andExpect(status().isBadRequest());
        admin.post(settle, Map.of("outcome", "MAYBE")).andExpect(status().isBadRequest());
        admin.post(settle, Map.of("outcome", "SUCCEEDED", "razorpayRefundId", "rfnd_Ab12Cd34Ef"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.razorpayRefundId").value("rfnd_Ab12Cd34Ef"));
        assertThat(orderStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(paymentStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(emails.count(p.email(), "we've refunded your")).isEqualTo(1);
        assertThat(audits(Actions.REFUND_SETTLED, p.number())).isEqualTo(1);
        assertThat(razorpay.refundCalls.get()).isEqualTo(1); // only the first, unconfirmed attempt
        admin.post(settle, Map.of("outcome", "FAILED")).andExpect(status().isConflict());
        admin.post("/api/admin/refunds/" + UUID.randomUUID() + "/settle", Map.of("outcome", "FAILED")).andExpect(status().isNotFound());
    }

    @Test
    void settleFailedFreesTheAmount() throws Exception {
        Paid p = paidOrder("cherry-berry-top", "S", 1);
        UUID id = pendingRefund(p, 30000);
        admin.post("/api/admin/refunds/" + id + "/settle", Map.of("outcome", "FAILED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(orderStatus(p.number())).isEqualTo("PAID");
        assertThat(detail(p.number()).path("refundablePaise").asLong()).isEqualTo(p.amount());
        assertThat(emails.count(p.email(), "refunded")).isZero();
    }

    @Test
    void razorpayRejectionMarksFailed422AndFreesAmount() throws Exception {
        Paid p = paidOrder("rosie-sip-mini-dress", "M", 1);
        stepUp(admin, ADMIN_PASSWORD);
        razorpay.rejectNext.set("The payment has been fully refunded already");
        refund(p.number(), p.amount(), "duplicate", false)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("The payment has been fully refunded already"));
        assertThat(jdbc.sql("select r.status from refunds r join orders o on o.id = r.order_id where o.number = :n").param("n", p.number())
                .query(String.class).single()).isEqualTo("FAILED");
        assertThat(orderStatus(p.number())).isEqualTo("PAID");
        assertThat(detail(p.number()).path("refundablePaise").asLong()).isEqualTo(p.amount());
        refund(p.number(), p.amount(), "second try", false).andExpect(status().isCreated());
        assertThat(orderStatus(p.number())).isEqualTo("REFUNDED");
    }

    @Test
    void refundNeedsStepUp() throws Exception {
        Paid p = paidOrder("lemonade-set", "M", 1);
        refund(p.number(), 1000, "goodwill", false).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        admin.post("/api/admin/refunds/" + UUID.randomUUID() + "/settle", Map.of("outcome", "FAILED"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        assertThat(refundRows(p.number())).isZero();
        assertThat(razorpay.refundCalls.get()).isZero();
        stepUp(admin, ADMIN_PASSWORD);
        clock.advance(Duration.ofMinutes(6));
        refund(p.number(), 1000, "goodwill", false).andExpect(status().isForbidden());
        assertThat(refundRows(p.number())).isZero();
    }

    @Test
    void restockRefusedAfterPickup() throws Exception {
        Paid shipped = paidOrder("avocado-set", "XS", 1);
        String waybill = shipments.create(shipped.number()).waybill();
        tracker.apply(Shipping.inTransit(waybill, clock.instant()));
        stepUp(admin, ADMIN_PASSWORD);
        refund(shipped.number(), shipped.amount(), "parcel lost", true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("the parcel has left — restock it when it comes back"));
        assertThat(refundRows(shipped.number())).isZero();
        // still waiting for pickup: restocking is fine
        Paid packed = paidOrder("avocado-set", "XS", 1);
        shipments.create(packed.number());
        int before = Fixtures.stock(jdbc, "avocado-set", "XS");
        refund(packed.number(), packed.amount(), "customer cancelled", true).andExpect(status().isCreated());
        assertThat(Fixtures.stock(jdbc, "avocado-set", "XS")).isEqualTo(before + 1);
        // without restock a shipped order can still be refunded in full
        refund(shipped.number(), shipped.amount(), "parcel lost", false).andExpect(status().isCreated());
        assertThat(orderStatus(shipped.number())).isEqualTo("REFUNDED");
    }

    private String capturedEvent(String paymentId, String razorpayOrderId, long amount) {
        return """
                {"entity":"event","event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,
                "currency":"INR","status":"captured","method":"upi"}}}}""".formatted(paymentId, razorpayOrderId, amount);
    }

    private static String newPaymentId() {
        return "pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }

    /** Razorpay captured less than the order total: Plan 2 marks it NEEDS_ATTENTION, claims no stock and refunds nothing. */
    private record Mismatch(String number, String paymentId, long captured, String email) {}

    private Mismatch amountMismatchOrder(String slug, String size) throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, slug, size, 1);
        String pay = newPaymentId();
        long captured = placed.amount() - 100;
        webhook(capturedEvent(pay, placed.razorpayOrderId(), captured), "evt_" + pay).andExpect(status().isOk());
        assertThat(orderStatus(placed.number())).isEqualTo("NEEDS_ATTENTION");
        return new Mismatch(placed.number(), pay, captured, Checkouts.email(c, json));
    }

    private String paymentStatusOf(String paymentId) {
        return jdbc.sql("select status from payments where razorpay_payment_id = :p").param("p", paymentId).query(String.class).single();
    }

    @Test
    void amountMismatchOrderCanBeRefunded() throws Exception {
        Mismatch m = amountMismatchOrder("cherry-berry-top", "L");
        int stock = Fixtures.stock(jdbc, "cherry-berry-top", "L");
        assertThat(detail(m.number()).path("refundablePaise").asLong()).isEqualTo(m.captured());
        stepUp(admin, ADMIN_PASSWORD);
        refund(m.number(), m.captured() + 1, "too much", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("you can refund between ₹1 and " + Money.format(m.captured())));
        refund(m.number(), m.captured(), "we couldn't match your payment to the order", false)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        assertThat(razorpay.refundedPayments).contains(m.paymentId());
        assertThat(orderStatus(m.number())).isEqualTo("REFUNDED");
        assertThat(paymentStatusOf(m.paymentId())).isEqualTo("REFUNDED");
        assertThat(Fixtures.stock(jdbc, "cherry-berry-top", "L")).isEqualTo(stock);
        assertThat(emails.count(m.email(), "we've refunded your")).isEqualTo(1);
        assertThat(detail(m.number()).path("refundablePaise").asLong()).isZero();
        refund(m.number(), 100, "again", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this order has no payment to refund"));
    }

    @Test
    void restockRefusedForNeedsAttention() throws Exception {
        Mismatch m = amountMismatchOrder("cherry-berry-top", "XS");
        int stock = Fixtures.stock(jdbc, "cherry-berry-top", "XS");
        stepUp(admin, ADMIN_PASSWORD);
        refund(m.number(), m.captured(), "we couldn't match your payment", true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this order's items were never taken from stock (or were already put back) — untick restock"));
        assertThat(refundRows(m.number())).isZero();
        assertThat(razorpay.refundCalls.get()).isZero();
        assertThat(Fixtures.stock(jdbc, "cherry-berry-top", "XS")).isEqualTo(stock);
    }

    @Test
    void severalUnrefundedPaymentsNeedTheDashboard() throws Exception {
        Mismatch m = amountMismatchOrder("rosie-sip-mini-dress", "S");
        String razorpayOrderId = jdbc.sql("select razorpay_order_id from orders where number = :n").param("n", m.number())
                .query(String.class).single();
        String second = newPaymentId();
        webhook(capturedEvent(second, razorpayOrderId, m.captured()), "evt_" + second).andExpect(status().isOk());
        stepUp(admin, ADMIN_PASSWORD);
        refund(m.number(), 1000, "which one", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this order has more than one payment — refund it from the Razorpay dashboard"));
        assertThat(refundRows(m.number())).isZero();
        // the order still opens: both payments listed, nothing refundable here
        JsonNode d = detail(m.number());
        assertThat(d.path("payments")).hasSize(2);
        assertThat(d.path("refundablePaise").asLong()).isZero();
    }

    @Test
    void lateSuccessAfterFailedSettleCompletesRefund() throws Exception {
        Paid p = paidOrder("lemonade-set", "XS", 1);
        razorpay.refundDelayMs = 800;
        var pool = Executors.newSingleThreadExecutor();
        try {
            Future<com.daze.admin.orders.dto.RefundView> inFlight =
                    pool.submit(() -> refunds.refund(actor, p.number(), p.amount(), "parcel lost", false));
            UUID id = null;
            for (int i = 0; i < 100 && id == null; i++) {
                id = jdbc.sql("select r.id from refunds r join orders o on o.id = r.order_id where o.number = :n and r.status = 'PENDING'")
                        .param("n", p.number()).query(UUID.class).optional().orElse(null);
                if (id == null) Thread.sleep(10);
            }
            assertThat(id).isNotNull();
            // an admin gives up on it while Razorpay is still answering
            assertThat(refunds.settle(actor, id, "FAILED", null).status()).isEqualTo("FAILED");
            assertThat(detail(p.number()).path("refundablePaise").asLong()).isEqualTo(p.amount());
            var view = inFlight.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(view.status()).isEqualTo("SUCCEEDED");
            assertThat(view.razorpayRefundId()).startsWith("rfnd_TEST");
            assertThat(refundStatus(id)).isEqualTo("SUCCEEDED");
        } finally {
            pool.shutdownNow();
        }
        assertThat(orderStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(paymentStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(detail(p.number()).path("refundablePaise").asLong()).isZero();
        assertThat(emails.count(p.email(), "we've refunded your")).isEqualTo(1);
    }

    /** A refund that Razorpay is still answering when an admin settles it as failed and then ships the order. */
    @Test
    void lateSuccessDoesNotRestockAnOrderShippedMeanwhile() throws Exception {
        Paid p = paidOrder("lemonade-set", "XS", 1);
        int held = Fixtures.stock(jdbc, "lemonade-set", "XS");
        razorpay.refundDelayMs = 1500;
        var pool = Executors.newSingleThreadExecutor();
        try {
            Future<com.daze.admin.orders.dto.RefundView> inFlight =
                    pool.submit(() -> refunds.refund(actor, p.number(), p.amount(), "customer cancelled", true));
            UUID id = null;
            for (int i = 0; i < 100 && id == null; i++) {
                id = jdbc.sql("select r.id from refunds r join orders o on o.id = r.order_id where o.number = :n and r.status = 'PENDING'")
                        .param("n", p.number()).query(UUID.class).optional().orElse(null);
                if (id == null) Thread.sleep(10);
            }
            assertThat(id).isNotNull();
            // while it's pending the order can't ship, so no shipment can appear between the request and the outcome
            assertThatThrownBy(() -> shipments.create(p.number())).isInstanceOf(ConflictException.class).hasMessage("settle the refund first");
            refunds.settle(actor, id, "FAILED", null);
            shipments.create(p.number());
            assertThat(inFlight.get(10, java.util.concurrent.TimeUnit.SECONDS).status()).isEqualTo("SUCCEEDED");
        } finally {
            pool.shutdownNow();
        }
        assertThat(orderStatus(p.number())).isEqualTo("REFUNDED");
        assertThat(Fixtures.stock(jdbc, "lemonade-set", "XS")).isEqualTo(held);
    }

    @Test
    void fullRefundWaitsForAnApprovedExchange() throws Exception {
        Paid p = paidOrder("avocado-set", "M", 1);
        tracker.apply(Shipping.delivered(shipments.create(p.number()).waybill(), clock.instant()));
        String itemId = json.readTree(p.customer().get("/api/account/orders/" + p.number()).andReturn().getResponse().getContentAsString())
                .path("items").get(0).path("id").asString();
        UUID exchange = UUID.fromString(body(p.customer().post("/api/account/orders/" + p.number() + "/exchanges",
                Map.of("itemId", itemId, "size", "L", "qty", 1, "reason", "a little tight")).andExpect(status().isCreated())).path("id").asString());
        admin.post("/api/admin/exchanges/" + exchange + "/approve", Map.of()).andExpect(status().isOk());
        stepUp(admin, ADMIN_PASSWORD);
        refund(p.number(), p.amount(), "changed their mind", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("cancel the exchange first"));
        assertThat(refundRows(p.number())).isZero();
        assertThat(razorpay.refundCalls.get()).isZero();
        // a partial refund is fine; the one that would complete the payment is not
        refund(p.number(), 10000, "goodwill", false).andExpect(status().isCreated());
        refund(p.number(), p.amount() - 10000, "the rest", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("cancel the exchange first"));
        admin.post("/api/admin/exchanges/" + exchange + "/cancel", Map.of("reason", "refunding instead")).andExpect(status().isOk());
        refund(p.number(), p.amount() - 10000, "the rest", false).andExpect(status().isCreated());
        assertThat(orderStatus(p.number())).isEqualTo("REFUNDED");
    }

    private UUID autoRefund(String paymentId) {
        return jdbc.sql("select id from refunds where razorpay_payment_id = :p and kind = 'AUTO'").param("p", paymentId).query(UUID.class).single();
    }

    /** A duplicate payment on a paid order whose automatic refund failed at Razorpay. */
    private UUID pendingDuplicate(TestClient c, Checkouts.Placed placed, String second) throws Exception {
        Checkouts.pay(c, placed);
        razorpay.failNext.set(true);
        webhook(capturedEvent(second, placed.razorpayOrderId(), placed.amount()), "evt_d_" + second).andExpect(status().isInternalServerError());
        return autoRefund(second);
    }

    @Test
    void settlingADuplicatePaymentsRefundLeavesThePaidOrderAlone() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "cherry-berry-top", "S", 1);
        String second = newPaymentId();
        UUID id = pendingDuplicate(c, placed, second);
        stepUp(admin, ADMIN_PASSWORD);
        long refundedEmails = emails.count(Checkouts.email(c, json), "refunded");
        admin.post("/api/admin/refunds/" + id + "/settle", Map.of("outcome", "SUCCEEDED", "razorpayRefundId", "rfnd_Dup" + second.substring(4, 12)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        assertThat(refundStatus(id)).isEqualTo("SUCCEEDED");
        assertThat(paymentStatusOf(second)).isEqualTo("REFUNDED");
        assertThat(orderStatus(placed.number())).isEqualTo("PAID");
        assertThat(paymentStatus(placed.number())).isEqualTo("AUTHORIZED"); // the order's own payment is untouched
        assertThat(emails.count(Checkouts.email(c, json), "refunded")).isEqualTo(refundedEmails);
        assertThat(detail(placed.number()).path("refundablePaise").asLong()).isEqualTo(placed.amount());
        assertThat(audits(Actions.REFUND_SETTLED, placed.number())).isEqualTo(1);
    }

    @Test
    void settlingAnAutomaticRefundNeedsStepUp() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "cherry-berry-top", "M", 1);
        UUID id = pendingDuplicate(c, placed, newPaymentId());
        admin.post("/api/admin/refunds/" + id + "/settle", Map.of("outcome", "FAILED"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        assertThat(refundStatus(id)).isEqualTo("PENDING");
    }

    /** Paid for a size that had sold out, and the automatic refund didn't get through. */
    private record SoldOut(String number, String paymentId, UUID refundId, long amount, String email) {}

    private SoldOut soldOutOrder(String slug, String size) throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, slug, size, 1);
        jdbc.sql("update product_variants set stock = 0 where id = :v").param("v", Fixtures.variant(jdbc, slug, size)).update();
        String pay = newPaymentId();
        razorpay.failNext.set(true);
        webhook(capturedEvent(pay, placed.razorpayOrderId(), placed.amount()), "evt_s_" + pay).andExpect(status().isInternalServerError());
        assertThat(orderStatus(placed.number())).isEqualTo("NEEDS_ATTENTION");
        return new SoldOut(placed.number(), pay, autoRefund(pay), placed.amount(), Checkouts.email(c, json));
    }

    @Test
    void settlingASoldOutRefundCompletesTheOrder() throws Exception {
        SoldOut o = soldOutOrder("rosie-sip-mini-dress", "L");
        stepUp(admin, ADMIN_PASSWORD);
        admin.post("/api/admin/refunds/" + o.refundId() + "/settle", Map.of("outcome", "SUCCEEDED", "razorpayRefundId", "rfnd_Sold" + o.paymentId().substring(4, 12)))
                .andExpect(status().isOk());
        assertThat(orderStatus(o.number())).isEqualTo("REFUNDED");
        assertThat(paymentStatusOf(o.paymentId())).isEqualTo("REFUNDED");
        assertThat(emails.count(o.email(), "we've refunded your")).isEqualTo(1);
        assertThat(Fixtures.stock(jdbc, "rosie-sip-mini-dress", "L")).isZero();
        assertThat(razorpay.refundCalls.get()).isEqualTo(1);
    }

    @Test
    void settlingAnAutomaticRefundFailedFreesTheAmount() throws Exception {
        SoldOut o = soldOutOrder("rosie-sip-mini-dress", "XS");
        assertThat(detail(o.number()).path("refundablePaise").asLong()).isZero();
        stepUp(admin, ADMIN_PASSWORD);
        admin.post("/api/admin/refunds/" + o.refundId() + "/settle", Map.of("outcome", "FAILED")).andExpect(status().isOk());
        assertThat(detail(o.number()).path("refundablePaise").asLong()).isEqualTo(o.amount());
        refund(o.number(), o.amount(), "we couldn't send your size", false).andExpect(status().isCreated());
        assertThat(orderStatus(o.number())).isEqualTo("REFUNDED");
        assertThat(razorpay.refundedPayments.stream().filter(o.paymentId()::equals).count()).isEqualTo(1);
    }

    /** An admin settles an automatic refund as failed while Razorpay is still answering, and Razorpay then makes it. */
    @Test
    void lateAutomaticSuccessIsRecordedAfterAFailedSettle() throws Exception {
        SoldOut o = soldOutOrder("pina-colada-pants", "S");
        razorpay.refundDelayMs = 1000;
        String redelivery = capturedEvent(o.paymentId(), jdbc.sql("select razorpay_order_id from orders where number = :n")
                .param("n", o.number()).query(String.class).single(), o.amount());
        var pool = Executors.newSingleThreadExecutor();
        try {
            int calls = razorpay.refundCalls.get();
            var inFlight = pool.submit(() -> webhook(redelivery, "evt_s_" + o.paymentId()));
            for (int i = 0; i < 100 && razorpay.refundCalls.get() == calls; i++) Thread.sleep(10);
            refunds.settle(actor, o.refundId(), "FAILED", null);
            inFlight.get(10, java.util.concurrent.TimeUnit.SECONDS).andExpect(status().isOk());
        } finally {
            pool.shutdownNow();
        }
        assertThat(refundStatus(o.refundId())).isEqualTo("SUCCEEDED");
        assertThat(orderStatus(o.number())).isEqualTo("REFUNDED");
        assertThat(detail(o.number()).path("refundablePaise").asLong()).isZero();
        assertThat(emails.count(o.email(), "we've refunded your")).isEqualTo(1);
    }

    @Test
    void secondPaymentOnAManuallyRefundedOrderIsRefunded() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "lemonade-set", "M", 1);
        Checkouts.pay(c, placed);
        String own = jdbc.sql("select razorpay_payment_id from orders where number = :n").param("n", placed.number()).query(String.class).single();
        stepUp(admin, ADMIN_PASSWORD);
        refund(placed.number(), placed.amount(), "customer cancelled", false).andExpect(status().isCreated());
        assertThat(orderStatus(placed.number())).isEqualTo("REFUNDED");
        String second = newPaymentId();
        webhook(capturedEvent(second, placed.razorpayOrderId(), placed.amount()), "evt_r_" + second).andExpect(status().isOk());
        webhook(capturedEvent(second, placed.razorpayOrderId(), placed.amount()), "evt_r2_" + second).andExpect(status().isOk());
        assertThat(razorpay.refundedPayments.stream().filter(second::equals).count()).isEqualTo(1);
        assertThat(jdbc.sql("select kind || ':' || status || ':' || reason from refunds where razorpay_payment_id = :p").param("p", second)
                .query(String.class).list()).containsExactly("AUTO:SUCCEEDED:duplicate payment for an order that was already paid");
        // a late webhook for the order's own payment refunds nothing more
        webhook(capturedEvent(own, placed.razorpayOrderId(), placed.amount()), "evt_r3_" + own).andExpect(status().isOk());
        assertThat(razorpay.refundedPayments.stream().filter(own::equals).count()).isEqualTo(1);
        assertThat(orderStatus(placed.number())).isEqualTo("REFUNDED");
    }

    /** The only payment on a refunded order that never became paid already has its refund row: nothing more goes back. */
    @Test
    void refundedMismatchPaymentIsNotRefundedAgain() throws Exception {
        Mismatch m = amountMismatchOrder("cherry-berry-top", "L");
        stepUp(admin, ADMIN_PASSWORD);
        refund(m.number(), m.captured(), "we couldn't match your payment", false).andExpect(status().isCreated());
        String rzOrder = jdbc.sql("select razorpay_order_id from orders where number = :n").param("n", m.number()).query(String.class).single();
        webhook(capturedEvent(m.paymentId(), rzOrder, m.captured()), "evt_again_" + m.paymentId()).andExpect(status().isOk());
        assertThat(razorpay.refundedPayments.stream().filter(m.paymentId()::equals).count()).isEqualTo(1);
    }

    @Test
    void autoRefundStillOncePerPayment() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "lemonade-set", "L", 1);
        Checkouts.pay(c, placed);
        String second = "pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        String body = """
                {"entity":"event","event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,
                "currency":"INR","status":"captured","method":"upi"}}}}""".formatted(second, placed.razorpayOrderId(), placed.amount());
        razorpay.failNext.set(true);
        webhook(body, "evt_a_" + second).andExpect(status().isInternalServerError());
        webhook(body, "evt_a_" + second).andExpect(status().isOk());   // redelivery retries the pending refund
        webhook(body, "evt_b_" + second).andExpect(status().isOk());   // another event for the same payment
        var rows = jdbc.sql("select kind || ':' || status from refunds where razorpay_payment_id = :p").param("p", second)
                .query(String.class).list();
        assertThat(rows).containsExactly("AUTO:SUCCEEDED");
        assertThat(razorpay.refundedPayments.stream().filter(second::equals).count()).isEqualTo(1);
        assertThat(orderStatus(placed.number())).isEqualTo("PAID");
        // the order's own payment can still be refunded by hand, in full
        stepUp(admin, ADMIN_PASSWORD);
        refund(placed.number(), placed.amount(), "customer changed their mind", false).andExpect(status().isCreated());
        assertThat(orderStatus(placed.number())).isEqualTo("REFUNDED");
    }

    private org.springframework.test.web.servlet.ResultActions webhook(String body, String eventId) throws Exception {
        return mvc.perform(post("/api/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8))
                .header("X-Razorpay-Signature", RazorpaySignatures.sign(body, "test_webhook_secret"))
                .header("X-Razorpay-Event-Id", eventId));
    }
}
