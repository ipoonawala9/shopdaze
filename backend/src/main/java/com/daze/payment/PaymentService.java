package com.daze.payment;

import com.daze.cart.CartService;
import com.daze.common.BadRequestException;
import com.daze.common.NotFoundException;
import com.daze.common.PaymentsUnavailableException;
import com.daze.inventory.InventoryService;
import com.daze.order.OrderEmails;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns a confirmed Razorpay payment into a paid order exactly once, whether the browser callback
 * or the webhook arrives first. Holds the order row lock while deciding; refunds and emails happen
 * only after that transaction commits.
 */
@Service
public class PaymentService {

    public enum Source { CHECKOUT, WEBHOOK }

    public enum ConfirmResult { PAID, ALREADY_PAID, REFUNDED, NEEDS_ATTENTION }

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    static final String SOLD_OUT_REASON = "the size sold out before your payment completed";
    static final String DUPLICATE_REASON = "duplicate payment for an order that was already paid";

    private record OrderRow(UUID id, String number, String status, long total, String paymentId, UUID userId, String razorpayOrderId) {}

    private record Decision(ConfirmResult result, boolean sendConfirmed, String refundPaymentId, long refundAmount, String refundReason,
            boolean refundClosesOrder) {
        static Decision of(ConfirmResult r) {
            return new Decision(r, false, null, 0, null, false);
        }
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final InventoryService inventory;
    private final CartService carts;
    private final RazorpayClient razorpay;
    private final RazorpayProperties keys;
    private final OrderEmails orderEmails;
    private final Clock clock;

    public PaymentService(JdbcClient jdbc, TransactionTemplate tx, InventoryService inventory, CartService carts,
            RazorpayClient razorpay, RazorpayProperties keys, OrderEmails orderEmails, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.inventory = inventory;
        this.carts = carts;
        this.razorpay = razorpay;
        this.keys = keys;
        this.orderEmails = orderEmails;
        this.clock = clock;
    }

    /** The browser's Razorpay success callback, for the signed-in owner of the order. */
    public PaymentConfirmation verifyCheckout(UUID userId, String number, VerifyPaymentRequest req) {
        OrderRow order = jdbc.sql(SELECT + " where o.number = :number and o.user_id = :user")
                .param("number", number).param("user", userId).query(this::row).optional()
                .orElseThrow(NotFoundException::new);
        if (order.razorpayOrderId() == null || !order.razorpayOrderId().equals(req.razorpayOrderId())) {
            throw new BadRequestException("that payment doesn't belong to this order");
        }
        if (!RazorpaySignatures.checkoutValid(req.razorpayOrderId(), req.razorpayPaymentId(), req.razorpaySignature(), keys.keySecret())) {
            throw new BadRequestException("we couldn't confirm that payment — if you were charged, it will be refunded automatically");
        }
        confirm(order.id(), req.razorpayPaymentId(), null, Source.CHECKOUT);
        String status = jdbc.sql("select status from orders where id = :id").param("id", order.id()).query(String.class).single();
        return new PaymentConfirmation(order.number(), status);
    }

    public Optional<UUID> orderIdForRazorpayOrder(String razorpayOrderId) {
        return jdbc.sql("select id from orders where razorpay_order_id = :rz").param("rz", razorpayOrderId).query(UUID.class).optional();
    }

    /**
     * Records a confirmed payment. {@code amountPaise} is null when only the signature is known
     * (browser callback); the webhook supplies the captured amount, which must equal the order total.
     */
    public ConfirmResult confirm(UUID orderId, String paymentId, Long amountPaise, Source source) {
        Decision d = tx.execute(status -> decide(orderId, paymentId, amountPaise, source));
        if (d.sendConfirmed()) {
            orderEmails.sendConfirmed(orderId);
        }
        if (d.refundPaymentId() != null) {
            boolean done = refund(orderId, d.refundPaymentId(), d.refundAmount(), d.refundReason(), d.refundClosesOrder());
            if (!done && source == Source.WEBHOOK) {
                // Leave the event unprocessed: Razorpay redelivers it and the PENDING refund is retried.
                throw new RefundPendingException(numberOf(orderId));
            }
        }
        return d.result();
    }

    /** A failed attempt: recorded for support; the order stays open so the shopper can try again. */
    public void recordFailed(UUID orderId, String paymentId, Long amountPaise) {
        upsertPayment(orderId, paymentId, amountPaise, "FAILED", Source.WEBHOOK);
    }

    private Decision decide(UUID orderId, String paymentId, Long amountPaise, Source source) {
        OrderRow order = jdbc.sql(SELECT + " where o.id = :id for update of o").param("id", orderId).query(this::row).single();
        String captured = source == Source.WEBHOOK ? "CAPTURED" : "AUTHORIZED";

        if ("PAID".equals(order.status())) {
            upsertPayment(orderId, paymentId, amountPaise, captured, source);
            if (paymentId.equals(order.paymentId())) {
                return Decision.of(ConfirmResult.ALREADY_PAID);
            }
            log.warn("second payment received for paid order {}; refunding it", order.number());
            return refundDue(orderId, paymentId, amountPaise != null ? amountPaise : order.total(), DUPLICATE_REASON, ConfirmResult.REFUNDED);
        }
        if ("REFUNDED".equals(order.status()) || "NEEDS_ATTENTION".equals(order.status())) {
            upsertPayment(orderId, paymentId, amountPaise, captured, source);
            if ("REFUNDED".equals(order.status()) && !paymentId.equals(order.paymentId()) && !hasRefund(paymentId)) {
                log.warn("second payment received for refunded order {}; refunding it", order.number());
                return refundDue(orderId, paymentId, amountPaise != null ? amountPaise : order.total(), DUPLICATE_REASON, ConfirmResult.REFUNDED);
            }
            ConfirmResult current = "REFUNDED".equals(order.status()) ? ConfirmResult.REFUNDED : ConfirmResult.NEEDS_ATTENTION;
            // A redelivery is our chance to retry a refund that failed earlier.
            return pendingRefund(paymentId)
                    .map(r -> new Decision(current, false, paymentId, r.amount(), r.reason(), SOLD_OUT_REASON.equals(r.reason())))
                    .orElse(Decision.of(current));
        }
        if (amountPaise != null && amountPaise != order.total()) {
            log.error("payment amount mismatch on order {}: captured {} vs total {}", order.number(), amountPaise, order.total());
            upsertPayment(orderId, paymentId, amountPaise, captured, source);
            setStatus(orderId, "NEEDS_ATTENTION");
            return Decision.of(ConfirmResult.NEEDS_ATTENTION);
        }
        // PENDING_PAYMENT, EXPIRED or CANCELLED: a real payment for a still-unpaid order.
        if (inventory.claimForPaidOrder(orderId)) {
            jdbc.sql("""
                            update orders set status = 'PAID', paid_at = :now, razorpay_payment_id = :pay, updated_at = :now
                            where id = :id""")
                    .param("now", Timestamp.from(clock.instant())).param("pay", paymentId).param("id", orderId).update();
            upsertPayment(orderId, paymentId, amountPaise, captured, source);
            jdbc.sql("""
                            update products p set sold_count = p.sold_count + i.qty
                            from (select product_id, sum(qty) as qty from order_items where order_id = :id group by product_id) i
                            where p.id = i.product_id""")
                    .param("id", orderId).update();
            // Remove only what was bought: a late webhook mustn't wipe a bag the shopper has since refilled.
            jdbc.sql("""
                            delete from cart_items where cart_id in (select id from carts where user_id = :user)
                              and variant_id in (select variant_id from order_items where order_id = :order)""")
                    .param("user", order.userId()).param("order", orderId).update();
            return new Decision(ConfirmResult.PAID, true, null, 0, null, false);
        }
        log.warn("payment for order {} arrived after its sizes sold out; refunding", order.number());
        upsertPayment(orderId, paymentId, amountPaise, captured, source);
        setStatus(orderId, "NEEDS_ATTENTION");
        inventory.release(orderId);
        return refundDue(orderId, paymentId, amountPaise != null ? amountPaise : order.total(), SOLD_OUT_REASON, ConfirmResult.REFUNDED);
    }

    /** Any refund of this payment, manual or automatic, whatever came of it. */
    private boolean hasRefund(String paymentId) {
        return jdbc.sql("select exists (select 1 from refunds where razorpay_payment_id = :p)").param("p", paymentId).query(Boolean.class).single();
    }

    private record PendingRefund(long amount, String reason) {}

    /**
     * Records (once) that this payment must be refunded, inside the deciding transaction. Already-refunded payments are left
     * alone. Only automatic refunds are one per payment; an admin's manual (partial) refunds are rows of their own.
     */
    private Decision refundDue(UUID orderId, String paymentId, long amount, String reason, ConfirmResult result) {
        jdbc.sql("""
                        insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind)
                        values (:o, :p, :a, :why, 'PENDING', 'AUTO') on conflict (razorpay_payment_id) where kind = 'AUTO' do nothing""")
                .param("o", orderId).param("p", paymentId).param("a", amount).param("why", reason).update();
        return pendingRefund(paymentId)
                .map(r -> new Decision(result, false, paymentId, r.amount(), r.reason(), SOLD_OUT_REASON.equals(r.reason())))
                .orElse(Decision.of(result));
    }

    private Optional<PendingRefund> pendingRefund(String paymentId) {
        return jdbc.sql("select amount_paise, reason from refunds where razorpay_payment_id = :p and status = 'PENDING' and kind = 'AUTO'")
                .param("p", paymentId)
                .query((rs, i) -> new PendingRefund(rs.getLong("amount_paise"), rs.getString("reason"))).optional();
    }

    /**
     * Runs after the deciding transaction commits. Returns false if Razorpay couldn't refund yet (for example the
     * payment isn't captured): the PENDING refund row stays, and the next delivery retries it.
     *
     * <p>Takes the order's lock first, then the refund's, as {@code RefundService} does. Razorpay is the truth: if an admin
     * settled the refund FAILED while Razorpay was still answering, it is recorded as SUCCEEDED after all.
     */
    private boolean refund(UUID orderId, String paymentId, long amount, String reason, boolean closesOrder) {
        String refundId;
        try {
            refundId = razorpay.refund(paymentId, amount, reason).id();
        } catch (PaymentsUnavailableException e) {
            log.error("refund failed for order {}; still pending, will retry on the next delivery", numberOf(orderId));
            return false;
        }
        Boolean closed = tx.execute(status -> {
            jdbc.sql("select id from orders where id = :id for update").param("id", orderId).query(UUID.class).single();
            int settled = jdbc.sql("""
                            update refunds set status = 'SUCCEEDED', razorpay_refund_id = :r
                            where razorpay_payment_id = :p and status in ('PENDING', 'FAILED') and kind = 'AUTO'""")
                    .param("r", refundId).param("p", paymentId).update();
            jdbc.sql("update payments set status = 'REFUNDED', updated_at = now() where razorpay_payment_id = :p").param("p", paymentId).update();
            if (settled > 0 && closesOrder) {
                return jdbc.sql("update orders set status = 'REFUNDED', updated_at = now() where id = :id and status = 'NEEDS_ATTENTION'")
                        .param("id", orderId).update() > 0;
            }
            return false;
        });
        if (Boolean.TRUE.equals(closed)) {
            orderEmails.sendRefunded(orderId, reason);
        }
        return true;
    }

    private String numberOf(UUID orderId) {
        return jdbc.sql("select number from orders where id = :id").param("id", orderId).query(String.class).single();
    }

    private void upsertPayment(UUID orderId, String paymentId, Long amountPaise, String status, Source source) {
        jdbc.sql("""
                        insert into payments (order_id, razorpay_payment_id, amount_paise, status, signature_verified, source)
                        values (:order, :pay, :amount, :status, true, :source)
                        on conflict (razorpay_payment_id) do update set
                          amount_paise = coalesce(excluded.amount_paise, payments.amount_paise),
                          -- a payment only moves forward: FAILED < AUTHORIZED < CAPTURED < REFUNDED
                          status = case when payments.status = 'REFUNDED' then 'REFUNDED'
                                        when 'CAPTURED' in (payments.status, excluded.status) then 'CAPTURED'
                                        when 'AUTHORIZED' in (payments.status, excluded.status) then 'AUTHORIZED'
                                        else excluded.status end,
                          updated_at = now()""")
                .param("order", orderId).param("pay", paymentId).param("amount", amountPaise).param("status", status)
                .param("source", source.name()).update();
    }

    private void setStatus(UUID orderId, String status) {
        jdbc.sql("update orders set status = :s, updated_at = now() where id = :id").param("s", status).param("id", orderId).update();
    }

    private static final String SELECT =
            "select o.id, o.number, o.status, o.total_paise, o.razorpay_payment_id, o.user_id, o.razorpay_order_id from orders o";

    private OrderRow row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new OrderRow(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("status"), rs.getLong("total_paise"),
                rs.getString("razorpay_payment_id"), rs.getObject("user_id", UUID.class), rs.getString("razorpay_order_id"));
    }
}
