package com.daze.exchange;

import com.daze.common.ConflictException;
import com.daze.common.NotFoundException;
import com.daze.common.TextSanitizer;
import com.daze.inventory.InventoryService;
import com.daze.order.OrderNumbers;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The shop's side of exchanges: approve (take the new size, open a ₹0 replacement order), reject,
 * mark the return received (restock the old size, release the replacement for shipping), or cancel an
 * approval. Plan 4 exposes these to the admin behind 2FA and the audit log.
 */
@Service
public class ExchangeAdminService {

    private record Req(UUID id, UUID orderId, UUID itemId, UUID productId, String status, String fromSize, String toSize, int qty,
            UUID replacementId, String productName, String number) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final InventoryService inventory;
    private final OrderNumbers numbers;
    private final ExchangeEmails emails;
    private final Clock clock;

    public ExchangeAdminService(JdbcClient jdbc, TransactionTemplate tx, InventoryService inventory, OrderNumbers numbers,
            ExchangeEmails emails, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.inventory = inventory;
        this.numbers = numbers;
        this.emails = emails;
        this.clock = clock;
    }

    public ExchangeView approve(UUID requestId, String note) {
        return approve(requestId, note, v -> {});
    }

    /** {@code inTx} runs inside the transaction after the writes (the admin audit row goes there); emails go after commit. */
    public ExchangeView approve(UUID requestId, String note, Consumer<ExchangeView> inTx) {
        String cleanNote = TextSanitizer.cleanOptional(note, "note", 300);
        Instant now = clock.instant();
        Req r = tx.execute(status -> {
            Req req = lockForPaidOrder(requestId, ExchangeStatus.REQUESTED);
            if (fullRefundPending(req.orderId())) {
                throw new ConflictException("settle the refund first");
            }
            inventory.take(variant(req.productId(), req.toSize()), req.qty());
            UUID replacement = jdbc.sql("""
                            insert into orders (number, user_id, status, kind, exchange_of, subtotal_paise, shipping_paise, total_paise,
                              shipping_method, packaging_name, contact_email, ship_name, ship_phone, ship_line1, ship_line2, ship_city,
                              ship_state, ship_pincode, idempotency_key, expires_at, created_at, updated_at)
                            select :number, o.user_id, 'AWAITING_RETURN', 'EXCHANGE', o.id, 0, 0, 0, o.shipping_method, o.packaging_name,
                              o.contact_email, o.ship_name, o.ship_phone, o.ship_line1, o.ship_line2, o.ship_city, o.ship_state, o.ship_pincode,
                              :key, :now, :now, :now
                            from orders o where o.id = :orig returning id""")
                    .param("number", numbers.next()).param("key", requestId).param("now", Timestamp.from(now)).param("orig", req.orderId())
                    .query(UUID.class).single();
            jdbc.sql("""
                            insert into order_items (order_id, product_id, variant_id, product_name, slug, size, image_url, unit_price_paise,
                              mrp_paise, qty, hsn_code, line_total_paise)
                            select :rep, i.product_id, :variant, i.product_name, i.slug, :size, i.image_url, i.unit_price_paise, i.mrp_paise,
                              :qty, i.hsn_code, 0
                            from order_items i where i.id = :item""")
                    .param("rep", replacement).param("variant", variant(req.productId(), req.toSize())).param("size", req.toSize())
                    .param("qty", req.qty()).param("item", req.itemId()).update();
            jdbc.sql("""
                            update exchange_requests set status = 'APPROVED', replacement_order_id = :rep, admin_note = :note,
                              decided_at = :now, updated_at = :now where id = :id""")
                    .param("rep", replacement).param("note", cleanNote).param("now", Timestamp.from(now)).param("id", requestId).update();
            inTx.accept(view(req, ExchangeStatus.APPROVED, now));
            return req;
        });
        emails.approved(requestId);
        return view(r, ExchangeStatus.APPROVED, now);
    }

    public ExchangeView reject(UUID requestId, String reason) {
        return reject(requestId, reason, v -> {});
    }

    public ExchangeView reject(UUID requestId, String reason, Consumer<ExchangeView> inTx) {
        String clean = TextSanitizer.cleanRequired(reason, "reason", 300);
        if (clean.codePointCount(0, clean.length()) < 3) {
            throw new com.daze.common.BadRequestException("reason must be 3–300 characters");
        }
        Instant now = clock.instant();
        Req r = tx.execute(status -> {
            Req req = lock(requestId, ExchangeStatus.REQUESTED);
            jdbc.sql("update exchange_requests set status = 'REJECTED', admin_note = :note, decided_at = :now, updated_at = :now where id = :id")
                    .param("note", clean).param("now", Timestamp.from(now)).param("id", requestId).update();
            inTx.accept(view(req, ExchangeStatus.REJECTED, now));
            return req;
        });
        emails.rejected(requestId);
        return view(r, ExchangeStatus.REJECTED, now);
    }

    public ExchangeView markReceived(UUID requestId) {
        return markReceived(requestId, v -> {});
    }

    public ExchangeView markReceived(UUID requestId, Consumer<ExchangeView> inTx) {
        Instant now = clock.instant();
        Req r = tx.execute(status -> {
            Req req = lockForPaidOrder(requestId, ExchangeStatus.APPROVED);
            inventory.restock(variant(req.productId(), req.fromSize()), req.qty());
            jdbc.sql("update orders set status = 'PAID', paid_at = :now, updated_at = :now where id = :rep and status = 'AWAITING_RETURN'")
                    .param("now", Timestamp.from(now)).param("rep", req.replacementId()).update();
            jdbc.sql("update exchange_requests set status = 'RECEIVED', received_at = :now, updated_at = :now where id = :id")
                    .param("now", Timestamp.from(now)).param("id", requestId).update();
            inTx.accept(view(req, ExchangeStatus.RECEIVED, now));
            return req;
        });
        return view(r, ExchangeStatus.RECEIVED, now);
    }

    public ExchangeView cancelApproved(UUID requestId, String reason) {
        return cancelApproved(requestId, reason, v -> {});
    }

    public ExchangeView cancelApproved(UUID requestId, String reason, Consumer<ExchangeView> inTx) {
        String clean = TextSanitizer.cleanOptional(reason, "reason", 300);
        Instant now = clock.instant();
        Req r = tx.execute(status -> {
            Req req = lock(requestId, ExchangeStatus.APPROVED);
            inventory.restock(variant(req.productId(), req.toSize()), req.qty());
            jdbc.sql("update orders set status = 'CANCELLED', updated_at = :now where id = :rep and status = 'AWAITING_RETURN'")
                    .param("now", Timestamp.from(now)).param("rep", req.replacementId()).update();
            jdbc.sql("update exchange_requests set status = 'CANCELLED', admin_note = coalesce(:note, admin_note), updated_at = :now where id = :id")
                    .param("note", clean).param("now", Timestamp.from(now)).param("id", requestId).update();
            inTx.accept(view(req, ExchangeStatus.CANCELLED, now));
            return req;
        });
        return view(r, ExchangeStatus.CANCELLED, now);
    }

    /**
     * Locks the original order, then the request (the order row always comes first, as refunds and shipments take it), and
     * refuses unless the order is still PAID: a refunded order mustn't also get a free replacement.
     */
    private Req lockForPaidOrder(UUID requestId, ExchangeStatus expected) {
        UUID orderId = jdbc.sql("select order_id from exchange_requests where id = :id").param("id", requestId).query(UUID.class)
                .optional().orElseThrow(NotFoundException::new);
        String orderStatus = jdbc.sql("select status from orders where id = :id for update").param("id", orderId).query(String.class).single();
        Req req = lock(requestId, expected);
        if (!"PAID".equals(orderStatus)) {
            throw new ConflictException("this order was refunded");
        }
        return req;
    }

    /** An admin's refund is waiting on Razorpay that would complete the payment. Read under the order's lock. */
    private boolean fullRefundPending(UUID orderId) {
        return jdbc.sql("""
                        select exists (select 1 from refunds r
                          join payments p on p.razorpay_payment_id = r.razorpay_payment_id
                          join orders o on o.id = r.order_id
                          where r.order_id = :o and r.kind = 'MANUAL' and r.status = 'PENDING'
                            and coalesce(p.amount_paise, o.total_paise) <= (select sum(x.amount_paise) from refunds x
                                  where x.razorpay_payment_id = r.razorpay_payment_id and x.status in ('SUCCEEDED', 'PENDING')))""")
                .param("o", orderId).query(Boolean.class).single();
    }

    private Req lock(UUID requestId, ExchangeStatus expected) {
        Req req = jdbc.sql("""
                        select r.id, r.order_id, r.order_item_id, i.product_id, r.status, i.size, r.requested_size, r.qty, r.replacement_order_id,
                               i.product_name, o.number
                        from exchange_requests r join order_items i on i.id = r.order_item_id join orders o on o.id = r.order_id
                        where r.id = :id for update of r""")
                .param("id", requestId)
                .query((rs, i) -> new Req(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class), rs.getObject("order_item_id", UUID.class),
                        rs.getObject("product_id", UUID.class), rs.getString("status"), rs.getString("size"), rs.getString("requested_size"),
                        rs.getInt("qty"), rs.getObject("replacement_order_id", UUID.class), rs.getString("product_name"), rs.getString("number")))
                .optional().orElseThrow(NotFoundException::new);
        if (!expected.name().equals(req.status())) {
            throw new ConflictException("this exchange is already " + req.status().toLowerCase(Locale.ROOT));
        }
        return req;
    }

    private UUID variant(UUID productId, String size) {
        return jdbc.sql("select id from product_variants where product_id = :p and size = :s").param("p", productId).param("s", size)
                .query(UUID.class).optional().orElseThrow(() -> new ConflictException("that size no longer exists for this product"));
    }

    private static ExchangeView view(Req r, ExchangeStatus status, Instant at) {
        return new ExchangeView(r.id(), r.number(), r.productName(), r.fromSize(), r.toSize(), r.qty(), status.name(), at, List.of());
    }
}
