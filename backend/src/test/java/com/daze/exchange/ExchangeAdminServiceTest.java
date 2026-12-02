package com.daze.exchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.common.ConflictException;
import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import com.daze.inventory.OutOfStockException;
import com.daze.support.Fixtures;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ExchangeAdminServiceTest extends ExchangeTestSupport {

    @Autowired ExchangeAdminService admin;
    @Autowired LoggingEmailSender emails;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;

    private UUID requestId;

    @BeforeEach
    void requested() throws Exception {
        String res = customer.post("/api/account/orders/" + number + "/exchanges", body(itemId, "L", 1, "a little tight"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        requestId = UUID.fromString(json.readTree(res).path("id").asString());
    }

    private String requestStatus() {
        return jdbc.sql("select status from exchange_requests where id = :id").param("id", requestId).query(String.class).single();
    }

    private String replacementNumber() {
        return jdbc.sql("select o.number from orders o join exchange_requests r on r.replacement_order_id = o.id where r.id = :id")
                .param("id", requestId).query(String.class).single();
    }

    @Test
    void approveCreatesZeroRupeeReplacementAndTakesStock() throws Exception {
        int before = stock("avocado-set", "L");
        clock.advance(java.time.Duration.ofMinutes(5)); // the replacement is newer than the original in the order list
        ExchangeView view = admin.approve(requestId, "looks fine");
        assertThat(view.status()).isEqualTo("APPROVED");
        assertThat(stock("avocado-set", "L")).isEqualTo(before - 1);
        var row = jdbc.sql("""
                        select o.kind, o.status, o.total_paise, o.exchange_of = orig.id as linked, i.size, i.qty, i.line_total_paise, i.unit_price_paise
                        from orders o join order_items i on i.order_id = o.id join orders orig on orig.number = :orig
                        where o.number = :n""")
                .param("orig", number).param("n", replacementNumber())
                .query((rs, i) -> new Object[] {rs.getString(1), rs.getString(2), rs.getLong(3), rs.getBoolean(4), rs.getString(5), rs.getInt(6),
                        rs.getLong(7), rs.getLong(8)})
                .single();
        assertThat(row).containsExactly("EXCHANGE", "AWAITING_RETURN", 0L, true, "L", 1, 0L, 127400L);
        EmailMessage m = emails.latestTo(email).orElseThrow();
        assertThat(m.subject()).isEqualTo("your exchange is approved ✿");
        assertThat(m.html()).contains("reply to this email and we'll send you the return address", "tags attached");
        customer.get("/api/account/orders")
                .andExpect(jsonPath("$[0].number").value(replacementNumber()))
                .andExpect(jsonPath("$[0].kind").value("EXCHANGE"))
                .andExpect(jsonPath("$[0].statusLabel").value("waiting for your return"));
        customer.get("/api/account/orders/" + number).andExpect(jsonPath("$.items[0].exchange.status").value("APPROVED"));
    }

    @Test
    void approvalEmailShowsReturnAddressWhenSet() throws Exception {
        jdbc.sql("update site_settings set value = value || '{\"returnAddress\": \"Dazé, 4 Studio Lane, Pune 411001\"}'::jsonb where key = 'shipping'").update();
        settings.evict();
        admin.approve(requestId, null);
        assertThat(emails.latestTo(email).orElseThrow().html()).contains("4 Studio Lane, Pune 411001");
    }

    @Test
    void approveWhenSizeSoldOutIs409AndChangesNothing() {
        jdbc.sql("update product_variants set stock = 0 where id = ?").param(Fixtures.variant(jdbc, "avocado-set", "L")).update();
        assertThatThrownBy(() -> admin.approve(requestId, null)).isInstanceOf(OutOfStockException.class);
        assertThat(requestStatus()).isEqualTo("REQUESTED");
        assertThat(stock("avocado-set", "L")).isZero();
        assertThat(jdbc.sql("select count(*) from orders where kind = 'EXCHANGE' and exchange_of = (select id from orders where number = :n)")
                .param("n", number).query(Long.class).single()).isZero();
    }

    @Test
    void approveTwiceIs409() {
        admin.approve(requestId, null);
        assertThatThrownBy(() -> admin.approve(requestId, null)).isInstanceOf(ConflictException.class)
                .hasMessage("this exchange is already approved");
    }

    private void setOrderStatus(String status) {
        jdbc.sql("update orders set status = :s where number = :n").param("s", status).param("n", number).update();
    }

    @Test
    void approveOnARefundedOrderIs409() {
        int before = stock("avocado-set", "L");
        setOrderStatus("REFUNDED");
        assertThatThrownBy(() -> admin.approve(requestId, null)).isInstanceOf(ConflictException.class).hasMessage("this order was refunded");
        assertThat(requestStatus()).isEqualTo("REQUESTED");
        assertThat(stock("avocado-set", "L")).isEqualTo(before);
        assertThat(jdbc.sql("select count(*) from orders where exchange_of = (select id from orders where number = :n)").param("n", number)
                .query(Long.class).single()).isZero();
    }

    @Test
    void markReceivedOnARefundedOrderIs409() {
        admin.approve(requestId, null);
        setOrderStatus("REFUNDED");
        int before = stock("avocado-set", "M");
        assertThatThrownBy(() -> admin.markReceived(requestId)).isInstanceOf(ConflictException.class).hasMessage("this order was refunded");
        assertThat(requestStatus()).isEqualTo("APPROVED");
        assertThat(stock("avocado-set", "M")).isEqualTo(before);
        // the way out: cancel the approval
        admin.cancelApproved(requestId, "refunded instead");
        assertThat(requestStatus()).isEqualTo("CANCELLED");
    }

    private void pendingManualRefund(long amount) {
        jdbc.sql("""
                        insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind)
                        select id, razorpay_payment_id, :a, 'parcel lost', 'PENDING', 'MANUAL' from orders where number = :n""")
                .param("a", amount).param("n", number).update();
    }

    /** A full refund still waiting on Razorpay would turn an approval into a refund plus a free replacement. */
    @Test
    void approveWhileAFullRefundIsPendingIs409() {
        pendingManualRefund(jdbc.sql("select total_paise from orders where number = :n").param("n", number).query(Long.class).single());
        assertThatThrownBy(() -> admin.approve(requestId, null)).isInstanceOf(ConflictException.class).hasMessage("settle the refund first");
        assertThat(requestStatus()).isEqualTo("REQUESTED");
    }

    @Test
    void approveWithAPartialRefundPendingIsFine() {
        pendingManualRefund(10000);
        admin.approve(requestId, null);
        admin.markReceived(requestId);
        assertThat(requestStatus()).isEqualTo("RECEIVED");
    }

    /** Approving waits for whoever holds the original order (a refund), and then sees what they did. */
    @Test
    void approveWaitsForTheOrderLock() throws Exception {
        var locked = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var refunding = pool.submit(() -> tx.executeWithoutResult(s -> {
                jdbc.sql("select id from orders where number = :n for update").param("n", number).query(UUID.class).single();
                locked.countDown();
                sleep(500);
                setOrderStatus("REFUNDED");
            }));
            locked.await();
            var approving = pool.submit(() -> admin.approve(requestId, null));
            assertThatThrownBy(approving::get).hasRootCauseInstanceOf(ConflictException.class).hasRootCauseMessage("this order was refunded");
            refunding.get();
        } finally {
            pool.shutdownNow();
        }
        assertThat(requestStatus()).isEqualTo("REQUESTED");
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void rejectStoresReasonAndEmails() throws Exception {
        admin.reject(requestId, "the item shows signs of wear");
        assertThat(requestStatus()).isEqualTo("REJECTED");
        EmailMessage m = emails.latestTo(email).orElseThrow();
        assertThat(m.subject()).isEqualTo("about your exchange request for " + number);
        assertThat(m.html()).contains("the item shows signs of wear");
        customer.get("/api/account/orders/" + number)
                .andExpect(jsonPath("$.items[0].exchange.status").value("REJECTED"))
                .andExpect(jsonPath("$.items[0].exchange.note").value("the item shows signs of wear"));
        assertThatThrownBy(() -> admin.reject(requestId, "still no")).isInstanceOf(ConflictException.class);
    }

    @Test
    void rejectNeedsAReason() {
        assertThatThrownBy(() -> admin.reject(requestId, " ")).isInstanceOf(com.daze.common.BadRequestException.class);
        assertThat(requestStatus()).isEqualTo("REQUESTED");
    }

    @Test
    void markReceivedRestocksOldSizeAndReleasesReplacement() throws Exception {
        admin.approve(requestId, null);
        int mBefore = stock("avocado-set", "M");
        admin.markReceived(requestId);
        assertThat(requestStatus()).isEqualTo("RECEIVED");
        assertThat(stock("avocado-set", "M")).isEqualTo(mBefore + 1);
        assertThat(jdbc.sql("select status = 'PAID' and paid_at is not null from orders where number = :n").param("n", replacementNumber())
                .query(Boolean.class).single()).isTrue();
        shipments.create(replacementNumber());
        assertThat(delhivery.lastShipment.get().declaredValuePaise()).isEqualTo(127400);
        assertThat(delhivery.lastShipment.get().productsDesc()).isEqualTo("Avocado Set L x1");
    }

    @Test
    void cancelApprovedRestocksNewSize() {
        int before = stock("avocado-set", "L");
        admin.approve(requestId, null);
        admin.cancelApproved(requestId, "customer changed their mind");
        assertThat(requestStatus()).isEqualTo("CANCELLED");
        assertThat(stock("avocado-set", "L")).isEqualTo(before);
        assertThat(jdbc.sql("select status from orders where number = :n").param("n", replacementNumber()).query(String.class).single())
                .isEqualTo("CANCELLED");
    }

    @Test
    void replacementHasNoReceipt() throws Exception {
        admin.approve(requestId, null);
        admin.markReceived(requestId);
        customer.get("/api/account/orders/" + replacementNumber())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.kind").value("EXCHANGE"))
                .andExpect(jsonPath("$.receiptAvailable").value(false));
        customer.get("/api/account/orders/" + replacementNumber() + "/receipt.pdf").andExpect(status().isNotFound());
    }

    @Test
    void replacementDeliveredEmailOffersNoExchange() throws Exception {
        admin.approve(requestId, null);
        admin.markReceived(requestId);
        deliverExisting(replacementNumber());
        EmailMessage m = emails.latestTo(email).orElseThrow();
        assertThat(m.subject()).contains(replacementNumber(), "has arrived");
        assertThat(m.html()).doesNotContain("wrong size?");
    }
}
