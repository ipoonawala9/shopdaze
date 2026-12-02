package com.daze.admin.orders;

import com.daze.admin.orders.dto.RefundView;
import com.daze.audit.AuditService;
import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.Money;
import com.daze.common.NotFoundException;
import com.daze.common.PaymentsUnavailableException;
import com.daze.common.TextSanitizer;
import com.daze.inventory.InventoryService;
import com.daze.order.OrderEmails;
import com.daze.payment.RazorpayClient;
import com.daze.payment.RazorpayClient.RazorpayRefundRef;
import com.daze.payment.RazorpayRejectedException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An admin's manual refunds through Razorpay, full or partial, several per payment up to what was paid.
 *
 * <p>Three steps, so money never moves inside a database transaction: (1) under the order's row lock, check what can still
 * be refunded and record a PENDING refund; (2) call Razorpay with no transaction open; (3) record the outcome. Razorpay
 * refusing (4xx) marks it FAILED; no answer leaves it PENDING for an admin to settle after checking the Razorpay dashboard.
 * While one manual refund is pending on a payment, no other can start and the order can't be shipped. A refund that would
 * complete the payment waits while an exchange on the order is approved. Emails go after the outcome commits.
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    static final String NO_PAYMENT = "this order has no payment to refund";
    static final String STILL_PENDING = "a refund for this order is still pending — settle it first";
    static final String PARCEL_LEFT = "the parcel has left — restock it when it comes back";
    static final String RESTOCK_NEEDS_FULL = "putting items back in stock goes with refunding everything that's left — untick it for a partial refund";
    static final String NOT_HELD = "this order's items were never taken from stock (or were already put back) — untick restock";
    static final String SEVERAL_PAYMENTS = "this order has more than one payment — refund it from the Razorpay dashboard";
    static final String EXCHANGE_OPEN = "cancel the exchange first";
    static final String UNCONFIRMED = "razorpay didn't confirm the refund — check the Razorpay dashboard, then settle it here";
    static final String UNRECORDED = "razorpay made the refund but we couldn't record it — check the Razorpay dashboard, then settle it here";
    static final Pattern REFUND_ID = Pattern.compile("^rfnd_[A-Za-z0-9]{6,30}$");
    static final long MIN_PAISE = 100;

    private record Order(UUID id, String number, String kind, String status, String paymentId) {}

    private record Payment(String id, long amount, String status) {}

    private record Row(UUID id, UUID orderId, String paymentId, long amount, String status, String kind, String reason, String razorpayRefundId,
            boolean restock, java.time.Instant createdAt) {
        RefundView view() {
            return new RefundView(id, amount, status, kind, reason, razorpayRefundId, createdAt);
        }
    }

    private record Requested(UUID refundId, String number, String paymentId, long amount, String reason) {}

    /** What step 3 did, for the after-commit email: {@code changed} false when there is nothing to tell the customer. */
    private record Outcome(RefundView view, UUID orderId, boolean changed, boolean full, long amount, String reason) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final RazorpayClient razorpay;
    private final InventoryService inventory;
    private final OrderEmails emails;
    private final AuditService audit;
    private final Clock clock;

    public RefundService(JdbcClient jdbc, TransactionTemplate tx, RazorpayClient razorpay, InventoryService inventory, OrderEmails emails,
            AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.razorpay = razorpay;
        this.inventory = inventory;
        this.emails = emails;
        this.audit = audit;
        this.clock = clock;
    }

    /** Refunds {@code amountPaise} of the order's payment through Razorpay. See the class comment for the steps. */
    public RefundView refund(UUID actor, String number, long amountPaise, String reason, boolean restock) {
        String why = cleanReason(reason);
        Requested req;
        try {
            req = tx.execute(status -> request(actor, number, amountPaise, why, restock));
        } catch (DuplicateKeyException e) {
            throw new ConflictException(STILL_PENDING); // the partial unique index behind the row lock
        }
        RazorpayRefundRef ref;
        try {
            ref = razorpay.refund(req.paymentId(), req.amount(), req.reason());
        } catch (RazorpayRejectedException e) {
            log.warn("razorpay refused a refund on order {}", req.number());
            tx.executeWithoutResult(status -> jdbc.sql("update refunds set status = 'FAILED' where id = :id and status = 'PENDING'")
                    .param("id", req.refundId()).update());
            throw e;
        } catch (RuntimeException e) {
            // A timeout or a 5xx doesn't tell us whether Razorpay refunded: the refund stays PENDING until an admin settles it.
            log.error("razorpay didn't confirm a refund on order {}: {}", req.number(), e.getClass().getSimpleName());
            throw new PaymentsUnavailableException(UNCONFIRMED);
        }
        Outcome outcome;
        try {
            outcome = tx.execute(status -> {
                Order order = lockOrder(orderIdOf(req.refundId()));
                return succeed(order, lockRefund(req.refundId()), ref.id());
            });
        } catch (ConflictException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("refund on order {} went through at razorpay but wasn't recorded: {}", req.number(), e.getClass().getSimpleName());
            throw new PaymentsUnavailableException(UNRECORDED);
        }
        notifyCustomer(outcome);
        return outcome.view();
    }

    /**
     * Records the outcome of a PENDING refund, manual or automatic, after an admin checked the Razorpay dashboard. SUCCEEDED
     * needs Razorpay's refund id and applies the same success step as {@link #refund}, without calling Razorpay.
     */
    public RefundView settle(UUID actor, UUID refundId, String outcome, String razorpayRefundId) {
        boolean succeeded;
        if ("SUCCEEDED".equals(outcome)) {
            succeeded = true;
        } else if ("FAILED".equals(outcome)) {
            succeeded = false;
        } else {
            throw new BadRequestException("choose whether the refund succeeded or failed");
        }
        String rzId = razorpayRefundId == null ? "" : razorpayRefundId.strip();
        if (succeeded && !REFUND_ID.matcher(rzId).matches()) {
            throw new BadRequestException("enter the refund id from the Razorpay dashboard (it starts with rfnd_)");
        }
        Outcome result;
        try {
            result = tx.execute(status -> {
                Order order = lockOrder(orderIdOf(refundId));
                Row row = lockRefund(refundId);
                if (!"PENDING".equals(row.status())) {
                    throw new ConflictException("only a pending refund can be settled");
                }
                Outcome o;
                if (succeeded) {
                    o = succeed(order, row, rzId);
                } else {
                    jdbc.sql("update refunds set status = 'FAILED' where id = :id").param("id", refundId).update();
                    o = new Outcome(withStatus(row, "FAILED", null), row.orderId(), false, false, row.amount(), row.reason());
                }
                Map<String, Object> after = new LinkedHashMap<>();
                after.put("refundId", refundId);
                after.put("outcome", outcome);
                after.put("amountPaise", row.amount());
                if (succeeded) {
                    after.put("razorpayRefundId", rzId);
                    after.put("fullyRefunded", o.full());
                }
                audit.record(actor, AuditService.Actions.REFUND_SETTLED, "order", order.number(), Map.of("status", "PENDING"), after);
                return o;
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException("that razorpay refund id is already recorded on another refund");
        }
        notifyCustomer(result);
        return result.view();
    }

    /**
     * What a manual refund could still return on this order now: 0 when there's no payment to refund, or when there are
     * several candidates (those go through the Razorpay dashboard). Never throws for that, so the order detail always opens.
     */
    public long refundablePaise(UUID orderId) {
        Order order = jdbc.sql(ORDER + " where id = :id").param("id", orderId).query(RefundService::order).optional()
                .orElseThrow(NotFoundException::new);
        List<Payment> candidates = candidatePayments(order);
        return candidates.size() == 1 ? Math.max(0, candidates.getFirst().amount() - committed(candidates.getFirst().id())) : 0L;
    }

    // ---- step 1 -------------------------------------------------------------------------------------------------------

    private Requested request(UUID actor, String number, long amount, String reason, boolean restock) {
        Order order = jdbc.sql(ORDER + " where number = :n for update").param("n", number).query(RefundService::order).optional()
                .orElseThrow(NotFoundException::new);
        Payment payment = refundablePayment(order).orElseThrow(() -> new ConflictException(NO_PAYMENT));
        boolean pending = jdbc.sql("select exists (select 1 from refunds where razorpay_payment_id = :p and kind = 'MANUAL' and status = 'PENDING')")
                .param("p", payment.id()).query(Boolean.class).single();
        if (pending) {
            throw new ConflictException(STILL_PENDING);
        }
        long refundable = Math.max(0, payment.amount() - committed(payment.id()));
        if (amount < MIN_PAISE || amount > refundable) {
            throw new BadRequestException("you can refund between ₹1 and " + Money.format(refundable));
        }
        if (amount == refundable && exchangeApproved(order.id())) {
            throw new ConflictException(EXCHANGE_OPEN); // or the customer gets the money and a free replacement
        }
        if (restock) {
            if (!"PAID".equals(order.status())) {
                throw new ConflictException(NOT_HELD);
            }
            if (amount != refundable) {
                throw new ConflictException(RESTOCK_NEEDS_FULL);
            }
            if (!parcelStillHere(order.id())) {
                throw new ConflictException(PARCEL_LEFT);
            }
        }
        UUID id = jdbc.sql("""
                        insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind, created_by, restock)
                        values (:o, :p, :a, :r, 'PENDING', 'MANUAL', :by, :restock) returning id""")
                .param("o", order.id()).param("p", payment.id()).param("a", amount).param("r", reason).param("by", actor)
                .param("restock", restock).query(UUID.class).single();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("refundId", id);
        after.put("amountPaise", amount);
        after.put("reason", reason);
        after.put("restock", restock);
        audit.record(actor, AuditService.Actions.REFUND_REQUESTED, "order", order.number(), null, after);
        return new Requested(id, order.number(), payment.id(), amount, reason);
    }

    /**
     * The payment a manual refund goes against: a SALE order's own captured or authorised payment
     * ({@code orders.razorpay_payment_id}). Plan 2 sets that only when an order becomes PAID, so a NEEDS_ATTENTION order
     * (amount mismatch, sold out) has none: then the order's captured/authorised payments that still have something to
     * refund (or a manual refund pending) are used. Exactly one → that one; none → empty; several → 409 (the dashboard).
     */
    private Optional<Payment> refundablePayment(Order order) {
        List<Payment> candidates = candidatePayments(order);
        if (candidates.size() > 1) {
            throw new ConflictException(SEVERAL_PAYMENTS);
        }
        return candidates.stream().findFirst();
    }

    private List<Payment> candidatePayments(Order order) {
        if (!"SALE".equals(order.kind()) || !List.of("PAID", "NEEDS_ATTENTION", "REFUNDED").contains(order.status())) {
            return List.of();
        }
        return jdbc.sql("""
                        select p.razorpay_payment_id, coalesce(p.amount_paise, o.total_paise) as amount, p.status
                        from payments p join orders o on o.id = p.order_id
                        where p.order_id = :o and p.status in ('CAPTURED', 'AUTHORIZED')
                          and (cast(:p as text) is null or p.razorpay_payment_id = cast(:p as text))
                          and (cast(:p as text) is not null
                               or coalesce(p.amount_paise, o.total_paise) > (select coalesce(sum(r.amount_paise), 0) from refunds r
                                    where r.razorpay_payment_id = p.razorpay_payment_id and r.status in ('SUCCEEDED', 'PENDING'))
                               or exists (select 1 from refunds r where r.razorpay_payment_id = p.razorpay_payment_id
                                    and r.kind = 'MANUAL' and r.status = 'PENDING'))
                        order by p.created_at, p.razorpay_payment_id""")
                .param("p", order.paymentId()).param("o", order.id())
                .query((rs, i) -> new Payment(rs.getString(1), rs.getLong(2), rs.getString(3))).list();
    }

    /** Refunded or on its way back: SUCCEEDED and PENDING refunds of every kind on the payment. */
    private long committed(String paymentId) {
        return jdbc.sql("select coalesce(sum(amount_paise), 0) from refunds where razorpay_payment_id = :p and status in ('SUCCEEDED', 'PENDING')")
                .param("p", paymentId).query(Long.class).single();
    }

    /** Read under the order's lock, which approving an exchange takes too. */
    private boolean exchangeApproved(UUID orderId) {
        return jdbc.sql("select exists (select 1 from exchange_requests where order_id = :o and status = 'APPROVED')")
                .param("o", orderId).query(Boolean.class).single();
    }

    private boolean noShipment(UUID orderId) {
        return !jdbc.sql("select exists (select 1 from shipments where order_id = :o and status not in ('FAILED', 'CANCELLED'))")
                .param("o", orderId).query(Boolean.class).single();
    }

    /** No live shipment, or one still waiting for pickup. */
    private boolean parcelStillHere(UUID orderId) {
        return jdbc.sql("select status from shipments where order_id = :o and status not in ('FAILED', 'CANCELLED')")
                .param("o", orderId).query(String.class).optional().map("MANIFESTED"::equals).orElse(true);
    }

    // ---- step 3 -------------------------------------------------------------------------------------------------------

    /**
     * Marks the (locked) refund SUCCEEDED. When the payment is now fully refunded the order and payment become REFUNDED,
     * and the lines go back in stock if the admin asked, the order still held them (PAID) and the parcel still hasn't left.
     * Caller holds the order lock ({@code order} is its state before this change).
     *
     * <p>A refund of a payment that isn't a PAID order's own (a duplicate payment) never touches the order. As with the
     * automatic path, an automatic refund emails the customer only when it closes a sold-out (NEEDS_ATTENTION) order.
     *
     * <p>A refund that was settled FAILED no longer held shipping back, so a live shipment may have been made since: then
     * nothing goes back in stock. (While it is PENDING no shipment can be created.)
     *
     * <p>Razorpay is the truth: if an admin settled the refund FAILED while Razorpay was still answering and Razorpay then
     * confirms it, the refund is recorded as SUCCEEDED after all (so the amount can't be refunded twice) and a warning logged.
     */
    private Outcome succeed(Order order, Row row, String razorpayRefundId) {
        if ("SUCCEEDED".equals(row.status())) {
            if (razorpayRefundId.equals(row.razorpayRefundId())) {
                return new Outcome(row.view(), row.orderId(), false, false, row.amount(), row.reason());
            }
            log.error("refund on order {} was already settled as succeeded with another razorpay id", order.number());
            throw new ConflictException("razorpay made this refund (" + razorpayRefundId + ") but it was already settled with "
                    + row.razorpayRefundId() + " — check the Razorpay dashboard");
        }
        if ("FAILED".equals(row.status())) {
            log.warn("refund on order {} was settled as failed, but razorpay confirmed it: recorded as succeeded", order.number());
        }
        jdbc.sql("update refunds set status = 'SUCCEEDED', razorpay_refund_id = :r where id = :id")
                .param("r", razorpayRefundId).param("id", row.id()).update();
        long paid = jdbc.sql("""
                        select coalesce(p.amount_paise, o.total_paise) from payments p join orders o on o.id = p.order_id
                        where p.razorpay_payment_id = :p""")
                .param("p", row.paymentId()).query(Long.class).single();
        long refunded = jdbc.sql("select coalesce(sum(amount_paise), 0) from refunds where razorpay_payment_id = :p and status = 'SUCCEEDED'")
                .param("p", row.paymentId()).query(Long.class).single();
        boolean paidBack = refunded >= paid;
        boolean duplicate = "PAID".equals(order.status()) && !row.paymentId().equals(order.paymentId());
        boolean full = paidBack && !duplicate;
        Timestamp now = Timestamp.from(clock.instant());
        if (paidBack) {
            jdbc.sql("update payments set status = 'REFUNDED', updated_at = :now where razorpay_payment_id = :p")
                    .param("now", now).param("p", row.paymentId()).update();
        }
        if (full) {
            jdbc.sql("update orders set status = 'REFUNDED', updated_at = :now where id = :id and status in ('PAID', 'NEEDS_ATTENTION')")
                    .param("now", now).param("id", row.orderId()).update();
            if (row.restock() && "PAID".equals(order.status())) {
                boolean here = "FAILED".equals(row.status()) ? noShipment(row.orderId()) : parcelStillHere(row.orderId());
                if (here) {
                    restockLines(row.orderId());
                } else {
                    // Picked up, or shipped after the refund was settled as failed: the items come back through the return.
                    log.warn("refund on order {} confirmed after it was shipped; items not restocked", order.number());
                }
            }
        }
        boolean tellCustomer = "MANUAL".equals(row.kind()) || (full && "NEEDS_ATTENTION".equals(order.status()));
        return new Outcome(withStatus(row, "SUCCEEDED", razorpayRefundId), row.orderId(), tellCustomer, full, row.amount(), row.reason());
    }

    private void restockLines(UUID orderId) {
        record Line(UUID variantId, int qty) {}
        jdbc.sql("select variant_id, qty from order_items where order_id = :o order by variant_id").param("o", orderId)
                .query((rs, i) -> new Line(rs.getObject("variant_id", UUID.class), rs.getInt("qty"))).list()
                .forEach(l -> inventory.restock(l.variantId(), l.qty()));
    }

    private void notifyCustomer(Outcome o) {
        if (!o.changed()) {
            return;
        }
        if (o.full()) {
            emails.sendRefunded(o.orderId(), o.reason());
        } else {
            emails.sendPartialRefund(o.orderId(), o.amount(), o.reason());
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------

    private static String cleanReason(String raw) {
        String s = TextSanitizer.cleanName(raw);
        int n = s.codePointCount(0, s.length());
        if (n < 3 || n > 200) {
            throw new BadRequestException("reason must be 3–200 characters");
        }
        return s;
    }

    private UUID orderIdOf(UUID refundId) {
        return jdbc.sql("select order_id from refunds where id = :id").param("id", refundId).query(UUID.class).optional()
                .orElseThrow(NotFoundException::new);
    }

    /** Every refund write takes the order's lock first, then the refund's: the same order as step 1, so no deadlocks. */
    private Order lockOrder(UUID orderId) {
        return jdbc.sql(ORDER + " where id = :id for update").param("id", orderId).query(RefundService::order).single();
    }

    private Row lockRefund(UUID refundId) {
        return jdbc.sql("""
                        select id, order_id, razorpay_payment_id, amount_paise, status, kind, reason, razorpay_refund_id, restock, created_at
                        from refunds where id = :id for update""")
                .param("id", refundId)
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class), rs.getString("razorpay_payment_id"),
                        rs.getLong("amount_paise"), rs.getString("status"), rs.getString("kind"), rs.getString("reason"),
                        rs.getString("razorpay_refund_id"), rs.getBoolean("restock"), rs.getTimestamp("created_at").toInstant()))
                .single();
    }

    private static RefundView withStatus(Row row, String status, String razorpayRefundId) {
        return new RefundView(row.id(), row.amount(), status, row.kind(), row.reason(), razorpayRefundId, row.createdAt());
    }

    private static final String ORDER = "select id, number, kind, status, razorpay_payment_id from orders";

    private static Order order(ResultSet rs, int i) throws SQLException {
        return new Order(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("kind"), rs.getString("status"),
                rs.getString("razorpay_payment_id"));
    }
}
