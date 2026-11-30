package com.daze.shipment;

import com.daze.order.OrderEmails;
import com.daze.shipping.DelhiveryClient.TrackingEvent;
import com.daze.shipping.DelhiveryClient.TrackingSnapshot;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Applies a tracking snapshot from Delhivery to our shipment: merges scan events, moves the status only
 * forward, and sends the shipped and delivered emails once each, after the update commits.
 */
@Component
public class ShipmentTracker {

    /** Customers can ask for a size exchange this long after delivery (policy: 48 hours). */
    public static final Duration EXCHANGE_WINDOW = Duration.ofHours(48);

    private static final Logger log = LoggerFactory.getLogger(ShipmentTracker.class);
    private static final int MAX_EVENTS = 100;

    private record Row(UUID id, UUID orderId, ShipmentStatus status, String events, String carrierStatus, Timestamp shippedAt,
            Timestamp outForDeliveryAt, Timestamp deliveredAt, Timestamp shippedEmailAt, Timestamp deliveredEmailAt) {}

    private record Outcome(boolean changed, UUID orderId, boolean sendShipped, Instant deliveredAt) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final OrderEmails emails;
    private final Clock clock;

    public ShipmentTracker(JdbcClient jdbc, TransactionTemplate tx, JsonMapper json, OrderEmails emails, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.emails = emails;
        this.clock = clock;
    }

    /** Returns true if the shipment changed (status, events or carrier status). Unknown waybills are ignored. */
    public boolean apply(TrackingSnapshot snap) {
        Outcome outcome = tx.execute(status -> update(snap));
        if (outcome == null || outcome.orderId() == null) {
            return false;
        }
        if (outcome.sendShipped()) {
            sendSafely(() -> emails.sendShipped(outcome.orderId(), snap.waybill()), "shipped");
        }
        if (outcome.deliveredAt() != null) {
            sendSafely(() -> emails.sendDelivered(outcome.orderId(), outcome.deliveredAt().plus(EXCHANGE_WINDOW)), "delivered");
        }
        return outcome.changed();
    }

    private Outcome update(TrackingSnapshot snap) {
        Row row = jdbc.sql("""
                        select id, order_id, status, events::text as events, carrier_status, shipped_at, out_for_delivery_at, delivered_at,
                               shipped_email_at, delivered_email_at
                        from shipments where waybill = :w for update""")
                .param("w", snap.waybill())
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
                        ShipmentStatus.valueOf(rs.getString("status")), rs.getString("events"), rs.getString("carrier_status"),
                        rs.getTimestamp("shipped_at"), rs.getTimestamp("out_for_delivery_at"), rs.getTimestamp("delivered_at"),
                        rs.getTimestamp("shipped_email_at"), rs.getTimestamp("delivered_email_at")))
                .optional().orElse(null);
        if (row == null) {
            return new Outcome(false, null, false, null);
        }
        Instant now = clock.instant();
        Instant at = snap.statusAt() != null ? snap.statusAt() : now;

        String mergedEvents = merge(row.events(), snap.scans());
        ShipmentStatus next = row.status();
        ShipmentStatus mapped = TrackingStatusMapper.map(snap.statusType(), snap.status()).orElse(null);
        if (mapped == null && snap.status() != null && !snap.status().isBlank()) {
            log.warn("unmapped delhivery status type={} status={}", snap.statusType(), snap.status());
        }
        if (mapped != null && !row.status().terminal() && (mapped.terminal() || mapped.rank() > row.status().rank())) {
            next = mapped;
        }
        boolean reachedShipped = next.rank() >= ShipmentStatus.IN_TRANSIT.rank() && next.rank() <= ShipmentStatus.DELIVERED.rank();
        Timestamp shippedAt = row.shippedAt() == null && reachedShipped ? Timestamp.from(at) : row.shippedAt();
        Timestamp outAt = row.outForDeliveryAt() == null && next == ShipmentStatus.OUT_FOR_DELIVERY ? Timestamp.from(at) : row.outForDeliveryAt();
        Timestamp deliveredAt = row.deliveredAt() == null && next == ShipmentStatus.DELIVERED ? Timestamp.from(at) : row.deliveredAt();

        boolean sendShipped = row.shippedEmailAt() == null && (next == ShipmentStatus.IN_TRANSIT || next == ShipmentStatus.OUT_FOR_DELIVERY);
        boolean sendDelivered = row.deliveredEmailAt() == null && next == ShipmentStatus.DELIVERED;
        Timestamp shippedEmailAt = row.shippedEmailAt();
        if (shippedEmailAt == null && (sendShipped || next == ShipmentStatus.DELIVERED)) {
            shippedEmailAt = Timestamp.from(now); // reaching delivered first means the "shipped" email would only arrive late
        }
        Timestamp deliveredEmailAt = sendDelivered ? Timestamp.from(now) : row.deliveredEmailAt();
        String carrierStatus = snap.status() == null || snap.status().isBlank() ? row.carrierStatus() : snap.status();

        boolean changed = next != row.status() || !mergedEvents.equals(normalise(row.events()))
                || !java.util.Objects.equals(carrierStatus, row.carrierStatus());
        jdbc.sql("""
                        update shipments set status = :status, events = :events::jsonb, carrier_status = :carrier, shipped_at = :shipped,
                          out_for_delivery_at = :ofd, delivered_at = :delivered, shipped_email_at = :shippedEmail,
                          delivered_email_at = :deliveredEmail, last_synced_at = :now, updated_at = :now
                        where id = :id""")
                .param("status", next.name()).param("events", mergedEvents).param("carrier", carrierStatus)
                .param("shipped", shippedAt).param("ofd", outAt).param("delivered", deliveredAt)
                .param("shippedEmail", shippedEmailAt).param("deliveredEmail", deliveredEmailAt)
                .param("now", Timestamp.from(now)).param("id", row.id())
                .update();
        return new Outcome(changed, row.orderId(), sendShipped, sendDelivered ? deliveredAt.toInstant() : null);
    }

    /** Existing events plus new scans, de-duplicated on (time, status, location), newest first, capped. */
    private String merge(String existingJson, List<TrackingEvent> scans) {
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        for (Map<String, Object> e : read(existingJson)) {
            byKey.putIfAbsent(key(e), e);
        }
        for (TrackingEvent s : scans == null ? List.<TrackingEvent>of() : scans) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("at", s.at() == null ? null : s.at().toString());
            e.put("status", s.status());
            e.put("location", s.location());
            e.put("detail", s.detail());
            byKey.putIfAbsent(key(e), e);
        }
        List<Map<String, Object>> all = new ArrayList<>(byKey.values());
        all.sort(Comparator.comparing((Map<String, Object> e) -> (String) e.get("at"), Comparator.nullsFirst(Comparator.naturalOrder())).reversed());
        if (all.size() > MAX_EVENTS) {
            all = new ArrayList<>(all.subList(0, MAX_EVENTS));
        }
        return json.writeValueAsString(all);
    }

    private String normalise(String existingJson) {
        return json.writeValueAsString(read(existingJson));
    }

    private List<Map<String, Object>> read(String existingJson) {
        List<Map<String, Object>> out = new ArrayList<>();
        JsonNode node = json.readTree(existingJson == null ? "[]" : existingJson);
        for (JsonNode e : node) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("at", e.path("at").isNull() || e.path("at").isMissingNode() ? null : e.path("at").asString());
            m.put("status", e.path("status").asString(""));
            m.put("location", e.path("location").asString(""));
            m.put("detail", e.path("detail").asString(""));
            out.add(m);
        }
        return out;
    }

    private static String key(Map<String, Object> e) {
        return e.get("at") + "|" + e.get("status") + "|" + e.get("location");
    }

    private static void sendSafely(Runnable send, String what) {
        try {
            send.run();
        } catch (RuntimeException e) {
            log.error("could not send {} email: {}", what, e.getClass().getSimpleName());
        }
    }
}
