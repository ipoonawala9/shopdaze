package com.daze.order;

import com.daze.config.DazeProperties;
import com.daze.email.EmailSender;
import com.daze.email.EmailTemplates;
import com.daze.email.OrderEmailData;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/** Builds and sends order emails. Call only after the transaction that changed the order commits. */
@Component
public class OrderEmails {

    private final JdbcClient jdbc;
    private final EmailSender email;
    private final EmailTemplates templates;
    private final DazeProperties props;

    public OrderEmails(JdbcClient jdbc, EmailSender email, EmailTemplates templates, DazeProperties props) {
        this.jdbc = jdbc;
        this.email = email;
        this.templates = templates;
        this.props = props;
    }

    public void sendConfirmed(UUID orderId) {
        email.send(templates.orderConfirmed(load(orderId)));
    }

    public void sendRefunded(UUID orderId, String reason) {
        email.send(templates.orderRefunded(load(orderId), reason));
    }

    /** Part of the order's payment was refunded by hand; the order itself carries on. */
    public void sendPartialRefund(UUID orderId, long amountPaise, String reason) {
        email.send(templates.orderPartiallyRefunded(load(orderId), amountPaise, reason));
    }

    public void sendShipped(UUID orderId, String waybill) {
        email.send(templates.orderShipped(load(orderId), waybill));
    }

    /** {@code exchangeDeadline} null for orders that can't be exchanged (replacements). */
    public void sendDelivered(UUID orderId, java.time.Instant exchangeDeadline) {
        String kind = jdbc.sql("select kind from orders where id = :id").param("id", orderId).query(String.class).single();
        email.send(templates.orderDelivered(load(orderId), "SALE".equals(kind) ? exchangeDeadline : null));
    }

    private OrderEmailData load(UUID orderId) {
        List<OrderEmailData.Line> lines = jdbc.sql("select product_name, size, qty, line_total_paise from order_items where order_id = :id order by product_name, size")
                .param("id", orderId)
                .query((rs, i) -> new OrderEmailData.Line(rs.getString("product_name"), rs.getString("size"), rs.getInt("qty"), rs.getLong("line_total_paise")))
                .list();
        return jdbc.sql("""
                        select o.number, o.packaging_name, o.contact_email, o.subtotal_paise, o.shipping_paise, o.total_paise,
                               o.ship_name, o.ship_line1, o.ship_line2, o.ship_city, o.ship_state, o.ship_pincode, u.full_name
                        from orders o join users u on u.id = o.user_id where o.id = :id""")
                .param("id", orderId)
                .query((rs, i) -> {
                    String number = rs.getString("number");
                    String full = rs.getString("full_name").strip();
                    String first = (full.contains(" ") ? full.substring(0, full.indexOf(' ')) : full).toLowerCase(java.util.Locale.ROOT);
                    String line2 = rs.getString("ship_line2");
                    String address = rs.getString("ship_name") + "\n" + rs.getString("ship_line1") + (line2 == null ? "" : ", " + line2)
                            + "\n" + rs.getString("ship_city") + ", " + rs.getString("ship_state") + " " + rs.getString("ship_pincode");
                    String url = UriComponentsBuilder.fromUriString(props.frontendUrl()).path("/orders/{n}").buildAndExpand(number).toUriString();
                    return new OrderEmailData(rs.getString("contact_email"), first, number, rs.getString("packaging_name"), lines,
                            rs.getLong("subtotal_paise"), rs.getLong("shipping_paise"), rs.getLong("total_paise"), address, url);
                })
                .single();
    }
}
