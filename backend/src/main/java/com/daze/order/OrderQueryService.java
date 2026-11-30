package com.daze.order;

import com.daze.common.NotFoundException;
import com.daze.order.dto.OrderDetail;
import com.daze.order.dto.OrderSummary;
import com.daze.shipment.TrackingQuery;
import com.daze.shipment.dto.Tracking;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Read side of a customer's orders. Expired and cancelled orders were never paid and aren't shown. */
@Service
public class OrderQueryService {

    static final Map<String, String> LABELS = Map.of(
            "PENDING_PAYMENT", "awaiting payment",
            "PAID", "confirmed",
            "REFUNDED", "refunded",
            "NEEDS_ATTENTION", "we're looking into it",
            "EXPIRED", "payment not completed",
            "CANCELLED", "cancelled");

    private final JdbcClient jdbc;
    private final Clock clock;
    private final TrackingQuery tracking;

    public OrderQueryService(JdbcClient jdbc, Clock clock, TrackingQuery tracking) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.tracking = tracking;
    }

    /** The customer-facing words for an order status. */
    public static String label(String status) {
        return LABELS.get(status);
    }

    public List<OrderSummary> list(UUID userId) {
        return jdbc.sql("""
                        select o.number, o.status, o.created_at, o.total_paise,
                               (select coalesce(sum(i.qty), 0) from order_items i where i.order_id = o.id) as item_count,
                               (select i.image_url from order_items i where i.order_id = o.id order by i.product_name, i.size limit 1) as first_image,
                               (select s.status from shipments s where s.order_id = o.id and s.status in """ + TrackingQuery.VISIBLE + """
                                 order by s.created_at desc limit 1) as shipment_status
                        from orders o
                        where o.user_id = :user and o.status not in ('EXPIRED', 'CANCELLED')
                        order by o.created_at desc""")
                .param("user", userId)
                .query((rs, i) -> new OrderSummary(rs.getString("number"), rs.getString("status"),
                        rs.getString("shipment_status") != null ? Tracking.LABELS.get(rs.getString("shipment_status")) : LABELS.get(rs.getString("status")),
                        rs.getTimestamp("created_at").toInstant(), rs.getLong("total_paise"), rs.getInt("item_count"), rs.getString("first_image")))
                .list();
    }

    public OrderDetail detail(UUID userId, String number) {
        record Head(UUID id, OrderDetail detail) {}
        Head head = jdbc.sql("""
                        select o.id, o.number, o.status, o.created_at, o.paid_at, o.subtotal_paise, o.shipping_paise, o.total_paise,
                               o.shipping_method, o.packaging_name, o.ship_name, o.ship_phone, o.ship_line1, o.ship_line2, o.ship_city,
                               o.ship_state, o.ship_pincode, o.expires_at, o.razorpay_payment_id
                        from orders o where o.user_id = :user and o.number = :number""")
                .param("user", userId).param("number", number)
                .query((rs, i) -> {
                    String status = rs.getString("status");
                    Timestamp paid = rs.getTimestamp("paid_at");
                    Instant expires = rs.getTimestamp("expires_at").toInstant();
                    return new Head(rs.getObject("id", UUID.class), new OrderDetail(rs.getString("number"), status, LABELS.get(status),
                            rs.getTimestamp("created_at").toInstant(), paid == null ? null : paid.toInstant(), List.of(),
                            rs.getLong("subtotal_paise"), rs.getLong("shipping_paise"), rs.getLong("total_paise"),
                            rs.getString("shipping_method"), rs.getString("packaging_name"),
                            new OrderDetail.Address(rs.getString("ship_name"), rs.getString("ship_phone"), rs.getString("ship_line1"),
                                    rs.getString("ship_line2"), rs.getString("ship_city"), rs.getString("ship_state"), rs.getString("ship_pincode")),
                            "PAID".equals(status), // a refunded order gets no receipt: it would look like proof of payment
                            "PENDING_PAYMENT".equals(status) && expires.isAfter(clock.instant()),
                            rs.getString("razorpay_payment_id"), null));
                })
                .optional()
                .orElseThrow(NotFoundException::new);
        List<OrderDetail.Item> items = jdbc.sql("""
                        select slug, product_name, size, image_url, qty, unit_price_paise, line_total_paise
                        from order_items where order_id = :id order by product_name, size""")
                .param("id", head.id())
                .query((rs, i) -> new OrderDetail.Item(rs.getString("slug"), rs.getString("product_name"), rs.getString("size"),
                        rs.getString("image_url"), rs.getInt("qty"), rs.getLong("unit_price_paise"), rs.getLong("line_total_paise")))
                .list();
        OrderDetail d = head.detail();
        Tracking t = tracking.forOrder(head.id()).orElse(null);
        return new OrderDetail(d.number(), d.status(), t != null ? t.statusLabel() : d.statusLabel(), d.createdAt(), d.paidAt(), items,
                d.subtotal(), d.shipping(), d.total(), d.shippingMethod(), d.packagingName(), d.shipTo(), d.receiptAvailable(),
                d.canRetryPayment(), d.paymentReference(), t);
    }

    public String contactEmail(UUID userId, String number) {
        return jdbc.sql("select contact_email from orders where user_id = :user and number = :number")
                .param("user", userId).param("number", number).query(String.class).single();
    }
}
