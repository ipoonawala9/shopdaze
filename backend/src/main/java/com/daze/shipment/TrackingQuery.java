package com.daze.shipment;

import com.daze.shipment.dto.Tracking;
import com.daze.shipping.DelhiveryClient.TrackingEvent;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads an order's customer-visible tracking: its latest shipment that Delhivery actually has. */
@Component
public class TrackingQuery {

    /** Shipments a customer can follow (not still being created, failed or cancelled). */
    public static final String VISIBLE = "('MANIFESTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELIVERED', 'RTO', 'LOST')";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public TrackingQuery(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public Optional<Tracking> forOrder(UUID orderId) {
        return jdbc.sql("select status, waybill, shipped_at, delivered_at, events::text as events from shipments where order_id = :o and status in "
                        + VISIBLE + " order by created_at desc limit 1")
                .param("o", orderId)
                .query((rs, i) -> new Tracking(rs.getString("status"), Tracking.LABELS.get(rs.getString("status")), rs.getString("waybill"),
                        instant(rs.getTimestamp("shipped_at")), instant(rs.getTimestamp("delivered_at")), events(rs.getString("events"))))
                .optional();
    }

    /** Parses a shipment's stored {@code events} JSON (newest first). */
    public List<TrackingEvent> events(String raw) {
        List<TrackingEvent> out = new ArrayList<>();
        for (JsonNode e : json.readTree(raw == null ? "[]" : raw)) {
            String at = e.path("at").isString() ? e.path("at").asString() : null;
            out.add(new TrackingEvent(at == null ? null : Instant.parse(at), e.path("status").asString(""), e.path("location").asString(""),
                    e.path("detail").asString("")));
        }
        return out;
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
