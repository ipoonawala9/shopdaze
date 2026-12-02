package com.daze.admin.orders;

import com.daze.admin.orders.dto.AdminOrderDetail;
import com.daze.admin.orders.dto.AdminOrderRow;
import com.daze.admin.orders.dto.NoteView;
import com.daze.admin.orders.dto.PaymentView;
import com.daze.admin.orders.dto.RefundView;
import com.daze.audit.AuditService;
import com.daze.common.BadRequestException;
import com.daze.common.LikeEscape;
import com.daze.common.NotFoundException;
import com.daze.common.PageResult;
import com.daze.exchange.ExchangeView;
import com.daze.order.OrderQueryService;
import com.daze.order.OrderStatus;
import com.daze.shipment.ShipmentView;
import com.daze.shipment.TrackingQuery;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The admin's read side of orders: the searchable list, the to-pack queue and one order in full. */
@Component
public class AdminOrderQuery {

    public static final int PAGE_SIZE = 25;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int MAX_Q = 100;

    private final JdbcClient jdbc;
    private final RefundService refunds;
    private final TrackingQuery tracking;
    private final AuditService audit;

    public AdminOrderQuery(JdbcClient jdbc, RefundService refunds, TrackingQuery tracking, AuditService audit) {
        this.jdbc = jdbc;
        this.refunds = refunds;
        this.tracking = tracking;
        this.audit = audit;
    }

    /**
     * Newest first. With no {@code status}, every status except PENDING_PAYMENT and EXPIRED; {@code ALL} lists everything.
     * {@code refund=PENDING} lists orders with a refund still pending, automatic or manual, whatever their status (unless one is
     * asked for); the overview's {@code pendingRefunds} counts the same orders.
     * {@code q} matches the number (prefix), the contact email or the ship-to name, case-insensitively. {@code from}/{@code to}
     * are India dates (yyyy-mm-dd), both inclusive.
     */
    public PageResult<AdminOrderRow> list(String status, String kind, String refund, String q, String from, String to, int page) {
        int p = Math.max(page, 0);
        StringBuilder where = new StringBuilder(" where true");
        Map<String, Object> params = new HashMap<>();
        String st = status == null ? "" : status.strip();
        String r = refund == null ? "" : refund.strip();
        if (!r.isEmpty()) {
            if (!"PENDING".equals(r)) {
                throw new BadRequestException("refund must be PENDING");
            }
            where.append(" and exists (select 1 from refunds r where r.order_id = o.id and r.status = 'PENDING')");
        }
        if (st.isEmpty() && r.isEmpty()) {
            where.append(" and o.status not in ('PENDING_PAYMENT', 'EXPIRED')");
        } else if (!st.isEmpty() && !"ALL".equals(st)) {
            if (Arrays.stream(OrderStatus.values()).noneMatch(s -> s.name().equals(st))) {
                throw new BadRequestException("unknown order status");
            }
            where.append(" and o.status = :status");
            params.put("status", st);
        }
        String k = kind == null ? "" : kind.strip();
        if (!k.isEmpty()) {
            if (!"SALE".equals(k) && !"EXCHANGE".equals(k)) {
                throw new BadRequestException("kind must be SALE or EXCHANGE");
            }
            where.append(" and o.kind = :kind");
            params.put("kind", k);
        }
        String term = q == null ? "" : q.strip();
        if (term.length() > MAX_Q) {
            term = term.substring(0, MAX_Q);
        }
        if (!term.isEmpty()) {
            where.append(" and (o.number ilike :prefix escape '\\' or o.contact_email ilike :q escape '\\' or o.ship_name ilike :q escape '\\')");
            params.put("prefix", LikeEscape.startsWith(term));
            params.put("q", LikeEscape.contains(term));
        }
        if (from != null && !from.isBlank()) {
            where.append(" and o.created_at >= :from");
            params.put("from", Timestamp.from(day(from).atStartOfDay(IST).toInstant()));
        }
        if (to != null && !to.isBlank()) {
            where.append(" and o.created_at < :to");
            params.put("to", Timestamp.from(day(to).plusDays(1).atStartOfDay(IST).toInstant()));
        }
        long total = jdbc.sql("select count(*) from orders o" + where).params(params).query(Long.class).single();
        List<AdminOrderRow> items = jdbc.sql(ROW + where + " order by o.created_at desc, o.number desc limit :limit offset :offset")
                .params(params).param("limit", PAGE_SIZE).param("offset", (long) p * PAGE_SIZE)
                .query(AdminOrderQuery::row).list();
        return new PageResult<>(items, p, PAGE_SIZE, total);
    }

    /** PAID orders of both kinds with no live shipment, oldest first: what's waiting to be packed. */
    public List<AdminOrderRow> toPack() {
        return jdbc.sql(ROW + "\n" + """
                         where o.status = 'PAID'
                           and not exists (select 1 from shipments s where s.order_id = o.id and s.status not in ('FAILED', 'CANCELLED'))
                         order by o.created_at, o.number""")
                .query(AdminOrderQuery::row).list();
    }

    /** A customer's orders, newest first, without the unpaid and expired ones (the admin lists' default). */
    public List<AdminOrderRow> forCustomer(UUID userId) {
        return jdbc.sql(ROW + "\n" + """
                         where o.user_id = :u and o.status not in ('PENDING_PAYMENT', 'EXPIRED')
                         order by o.created_at desc, o.number desc limit 200""")
                .param("u", userId).query(AdminOrderQuery::row).list();
    }

    /** One order in full. Every view is audited (ORDER_VIEWED): it shows the customer's personal details. */
    public AdminOrderDetail view(UUID actor, String number) {
        AdminOrderDetail d = detail(number);
        audit.recordNow(actor, AuditService.Actions.ORDER_VIEWED, "order", number, null, null);
        return d;
    }

    AdminOrderDetail detail(String number) {
        record Head(UUID id, AdminOrderDetail d) {}
        Head head = jdbc.sql("""
                        select o.id, o.number, o.status, o.kind, o.created_at, o.paid_at, o.user_id, u.full_name, o.contact_email,
                               o.ship_name, o.ship_phone, o.ship_line1, o.ship_line2, o.ship_city, o.ship_state, o.ship_pincode,
                               o.shipping_method, o.packaging_name, o.subtotal_paise, o.discount_paise, o.shipping_paise, o.tax_paise,
                               o.total_paise, x.number as exchange_of
                        from orders o join users u on u.id = o.user_id left join orders x on x.id = o.exchange_of
                        where o.number = :n""")
                .param("n", number)
                .query((rs, i) -> new Head(rs.getObject("id", UUID.class), new AdminOrderDetail(rs.getString("number"), rs.getString("status"),
                        null, rs.getString("kind"), instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("paid_at")),
                        rs.getObject("user_id", UUID.class), rs.getString("full_name"), rs.getString("contact_email"),
                        new AdminOrderDetail.Address(rs.getString("ship_name"), rs.getString("ship_phone"), rs.getString("ship_line1"),
                                rs.getString("ship_line2"), rs.getString("ship_city"), rs.getString("ship_state"), rs.getString("ship_pincode")),
                        rs.getString("shipping_method"), rs.getString("packaging_name"), rs.getLong("subtotal_paise"), rs.getLong("discount_paise"),
                        rs.getLong("shipping_paise"), rs.getLong("tax_paise"), rs.getLong("total_paise"), List.of(), List.of(), List.of(), 0, null,
                        List.of(), List.of(), rs.getString("exchange_of"), List.of())))
                .optional().orElseThrow(NotFoundException::new);
        UUID id = head.id();
        AdminOrderDetail d = head.d();

        List<AdminOrderDetail.Item> items = jdbc.sql("""
                        select id, slug, product_name, size, image_url, qty, unit_price_paise, line_total_paise
                        from order_items where order_id = :o order by product_name, size""")
                .param("o", id)
                .query((rs, i) -> new AdminOrderDetail.Item(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("product_name"),
                        rs.getString("size"), rs.getString("image_url"), rs.getInt("qty"), rs.getLong("unit_price_paise"), rs.getLong("line_total_paise")))
                .list();
        List<PaymentView> payments = jdbc.sql("""
                        select razorpay_payment_id, status, amount_paise, method, created_at from payments
                        where order_id = :o order by created_at, razorpay_payment_id""")
                .param("o", id)
                .query((rs, i) -> new PaymentView(rs.getString("razorpay_payment_id"), rs.getString("status"), rs.getObject("amount_paise", Long.class),
                        rs.getString("method"), instant(rs.getTimestamp("created_at"))))
                .list();
        List<RefundView> refundList = jdbc.sql("""
                        select id, amount_paise, status, kind, reason, razorpay_refund_id, created_at from refunds
                        where order_id = :o order by created_at, id""")
                .param("o", id)
                .query((rs, i) -> new RefundView(rs.getObject("id", UUID.class), rs.getLong("amount_paise"), rs.getString("status"),
                        rs.getString("kind"), rs.getString("reason"), rs.getString("razorpay_refund_id"), instant(rs.getTimestamp("created_at"))))
                .list();
        ShipmentView shipment = jdbc.sql("""
                        select status, waybill, failure_reason, events::text as events from shipments
                        where order_id = :o order by status not in ('FAILED', 'CANCELLED') desc, created_at desc limit 1""")
                .param("o", id)
                .query((rs, i) -> new ShipmentView(number, rs.getString("status"), rs.getString("waybill"), rs.getString("failure_reason"),
                        tracking.events(rs.getString("events"))))
                .optional().orElse(null);
        List<ExchangeView> exchanges = jdbc.sql("""
                        select r.id, i.product_name, i.size, r.requested_size, r.qty, r.status, r.created_at,
                               array(select e.v ->> 'url' from jsonb_array_elements(r.photos) with ordinality as e(v, n) order by e.n) as photo_urls
                        from exchange_requests r join order_items i on i.id = r.order_item_id
                        where r.order_id = :o order by r.created_at desc""")
                .param("o", id)
                .query((rs, i) -> {
                    java.sql.Array photos = rs.getArray("photo_urls");
                    return new ExchangeView(rs.getObject("id", UUID.class), number, rs.getString("product_name"), rs.getString("size"),
                            rs.getString("requested_size"), rs.getInt("qty"), rs.getString("status"), instant(rs.getTimestamp("created_at")),
                            photos == null ? List.of() : List.of((String[]) photos.getArray()));
                })
                .list();
        List<NoteView> notes = jdbc.sql("""
                        select u.full_name, n.body, n.created_at from order_notes n join users u on u.id = n.author_id
                        where n.order_id = :o order by n.created_at, n.id""")
                .param("o", id)
                .query((rs, i) -> new NoteView(rs.getString("full_name"), rs.getString("body"), instant(rs.getTimestamp("created_at"))))
                .list();
        List<String> replacements = jdbc.sql("select number from orders where exchange_of = :o order by created_at, number")
                .param("o", id).query(String.class).list();
        String label = OrderQueryService.label(d.status(), shipment == null ? null : shipment.status());
        return new AdminOrderDetail(d.number(), d.status(), label, d.kind(), d.createdAt(), d.paidAt(), d.customerId(), d.customerName(), d.email(),
                d.shipTo(), d.shippingMethod(), d.packagingName(), d.subtotalPaise(), d.discountPaise(), d.shippingPaise(), d.taxPaise(),
                d.totalPaise(), items, payments, refundList, refunds.refundablePaise(id), shipment, exchanges, notes, d.exchangeOf(), replacements);
    }

    private static LocalDate day(String raw) {
        try {
            return LocalDate.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new BadRequestException("dates look like 2026-12-01");
        }
    }

    private static final String ROW = """
            select o.number, o.created_at, o.status, o.kind, o.ship_name, o.contact_email, o.total_paise,
                   (select coalesce(sum(i.qty), 0) from order_items i where i.order_id = o.id) as item_count,
                   (select s.status from shipments s where s.order_id = o.id
                     order by s.status not in ('FAILED', 'CANCELLED') desc, s.created_at desc limit 1) as shipment_status,
                   exists (select 1 from refunds r where r.order_id = o.id and r.kind = 'MANUAL' and r.status = 'PENDING') as refund_pending
            from orders o""";

    private static AdminOrderRow row(ResultSet rs, int i) throws SQLException {
        String status = rs.getString("status");
        String shipment = rs.getString("shipment_status");
        return new AdminOrderRow(rs.getString("number"), instant(rs.getTimestamp("created_at")), status, OrderQueryService.label(status, shipment),
                rs.getString("kind"), rs.getString("ship_name"), rs.getString("contact_email"), rs.getLong("total_paise"), rs.getInt("item_count"),
                shipment, rs.getBoolean("refund_pending"));
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
