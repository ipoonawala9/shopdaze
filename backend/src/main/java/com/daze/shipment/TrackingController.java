package com.daze.shipment;

import com.daze.common.NotFoundException;
import com.daze.common.TextSanitizer;
import com.daze.order.OrderQueryService;
import com.daze.shipment.dto.Tracking;
import com.daze.shipment.dto.TrackRequest;
import com.daze.shipment.dto.TrackingView;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Public "track your order": order number + the email used at checkout. Rate-limited per IP. */
@RestController
class TrackingController {

    private static final Pattern NUMBER = Pattern.compile("^DZ-\\d{5,10}$");
    private static final String NOT_FOUND = "we couldn't find an order with those details";

    private record Row(UUID id, String number, String status, Instant createdAt, String city) {}

    private final JdbcClient jdbc;
    private final TrackingQuery tracking;

    TrackingController(JdbcClient jdbc, TrackingQuery tracking) {
        this.jdbc = jdbc;
        this.tracking = tracking;
    }

    @PostMapping("/api/track")
    TrackingView track(@Valid @RequestBody TrackRequest req) {
        String number = TextSanitizer.stripControl(req.orderNumber()).strip().toUpperCase(Locale.ROOT);
        String email = TextSanitizer.normaliseEmail(req.email());
        if (!NUMBER.matcher(number).matches()) {
            throw new NotFoundException(NOT_FOUND);
        }
        Row row = jdbc.sql("""
                        select id, number, status, created_at, ship_city from orders
                        where number = :n and lower(contact_email) = :e and status not in ('EXPIRED', 'CANCELLED')""")
                .param("n", number).param("e", email)
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant(), rs.getString("ship_city")))
                .optional().orElseThrow(() -> new NotFoundException(NOT_FOUND));
        Tracking t = tracking.forOrder(row.id()).orElse(null);
        String label = t != null ? t.statusLabel() : OrderQueryService.label(row.status());
        return new TrackingView(row.number(), label, row.createdAt(), row.city(), t);
    }
}
