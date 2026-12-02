package com.daze.shipment;

import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.NotFoundException;
import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import com.daze.shipping.DelhiveryClient;
import com.daze.shipping.DelhiveryClient.ShipmentRequest;
import com.daze.shipping.DelhiveryRejectedException;
import com.daze.shipping.ShippingMethod;
import com.daze.shipping.ShippingUnavailableException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The shop's side of shipping: register a paid order with Delhivery, print its label, book a pickup.
 * Delhivery calls run between short transactions, never inside one. Plan 4 exposes these to the admin.
 */
@Service
public class ShipmentService {

    private static final Logger log = LoggerFactory.getLogger(ShipmentService.class);
    private static final Duration CREATING_TIMEOUT = Duration.ofMinutes(2);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private record Live(UUID id, String status, String waybill, String failureReason, Instant createdAt) {}

    private record Start(UUID shipmentId, UUID orderId, ShipmentView existing) {}

    private record Line(String name, String size, int qty, long unitPrice, int weightGrams) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final DelhiveryClient delhivery;
    private final SettingsService settings;
    private final ActiveShipmentsFlag flag;
    private final Clock clock;

    public ShipmentService(JdbcClient jdbc, TransactionTemplate tx, DelhiveryClient delhivery, SettingsService settings,
            ActiveShipmentsFlag flag, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.delhivery = delhivery;
        this.settings = settings;
        this.flag = flag;
        this.clock = clock;
    }

    /** Registers a paid order with Delhivery. Idempotent: an order with a live shipment gets that shipment back. */
    public ShipmentView create(String orderNumber) {
        Instant now = clock.instant();
        Start start = tx.execute(status -> {
            record Ord(UUID id, String status) {}
            Ord order = jdbc.sql("select id, status from orders where number = :n for update").param("n", orderNumber)
                    .query((rs, i) -> new Ord(rs.getObject("id", UUID.class), rs.getString("status")))
                    .optional().orElseThrow(NotFoundException::new);
            if (!"PAID".equals(order.status())) {
                throw new ConflictException("only paid orders can be shipped");
            }
            refuseWhileRefundPending(order.id());
            Optional<Live> live = liveShipment(order.id(), true);
            if (live.isPresent()) {
                Live l = live.get();
                if (!"CREATING".equals(l.status())) {
                    return new Start(null, order.id(), new ShipmentView(orderNumber, l.status(), l.waybill(), l.failureReason()));
                }
                if (l.createdAt().isAfter(now.minus(CREATING_TIMEOUT))) {
                    throw new ConflictException("this shipment is already being created");
                }
                markFailed(l.id(), "interrupted", now);
            }
            UUID id = jdbc.sql("insert into shipments (order_id, status, created_at, updated_at) values (:o, 'CREATING', :now, :now) returning id")
                    .param("o", order.id()).param("now", Timestamp.from(now)).query(UUID.class).single();
            return new Start(id, order.id(), null);
        });
        if (start.existing() != null) {
            return start.existing();
        }
        ShippingSettings s = settings.shipping();
        if (s.pickupLocation() == null || s.pickupLocation().isBlank()) {
            String reason = "set the delhivery pickup location first";
            tx.executeWithoutResult(status -> markFailed(start.shipmentId(), reason, clock.instant()));
            throw new ShippingUnavailableException(reason);
        }
        String waybill;
        try {
            waybill = delhivery.createShipment(request(orderNumber, start.orderId(), s));
        } catch (DelhiveryRejectedException e) {
            tx.executeWithoutResult(status -> markFailed(start.shipmentId(), e.getMessage(), clock.instant()));
            throw e;
        } catch (RuntimeException e) {
            // A timeout or error doesn't mean Delhivery didn't create it: retrying blindly could make a second
            // waybill or be refused as a duplicate. Whoever retries must look in Delhivery One first.
            String reason = "delhivery didn't confirm this shipment — check Delhivery One for " + orderNumber + " before trying again";
            log.warn("delhivery create for {} unconfirmed: {}", orderNumber, e.getClass().getSimpleName());
            tx.executeWithoutResult(status -> markFailed(start.shipmentId(), reason, clock.instant()));
            throw new ShippingUnavailableException(reason);
        }
        Integer updated = tx.execute(status -> jdbc.sql("""
                        update shipments set status = 'MANIFESTED', waybill = :wb, carrier_status = 'Manifested', updated_at = :now
                        where id = :id and status = 'CREATING'""")
                .param("wb", waybill).param("now", Timestamp.from(clock.instant())).param("id", start.shipmentId()).update());
        if (updated == null || updated == 0) {
            // This attempt was given up on (marked interrupted) while Delhivery was still answering.
            log.error("delhivery created waybill {} for {} after the attempt was abandoned", waybill, orderNumber);
            throw new ConflictException("delhivery created waybill " + waybill + " for " + orderNumber
                    + " after this attempt was abandoned — check Delhivery One and record it if the other shipment isn't the one to keep");
        }
        flag.markActive();
        return new ShipmentView(orderNumber, "MANIFESTED", waybill, null);
    }

    /**
     * Records a waybill that already exists in Delhivery One (e.g. after an unconfirmed create) without
     * calling Delhivery again. The order must be paid, have no manual refund pending and no live shipment.
     */
    public ShipmentView recordExisting(String orderNumber, String waybill) {
        String wb = waybill == null ? "" : waybill.strip();
        if (wb.isEmpty() || wb.length() > 40 || !wb.matches("[A-Za-z0-9-]+")) {
            throw new BadRequestException("enter the waybill number from Delhivery One");
        }
        Instant now = clock.instant();
        tx.executeWithoutResult(status -> {
            record Ord(UUID id, String status) {}
            Ord order = jdbc.sql("select id, status from orders where number = :n for update").param("n", orderNumber)
                    .query((rs, i) -> new Ord(rs.getObject("id", UUID.class), rs.getString("status")))
                    .optional().orElseThrow(NotFoundException::new);
            if (!"PAID".equals(order.status())) {
                throw new ConflictException("only paid orders can be shipped");
            }
            refuseWhileRefundPending(order.id());
            if (liveShipment(order.id(), true).isPresent()) {
                throw new ConflictException("this order already has a shipment");
            }
            jdbc.sql("""
                            insert into shipments (order_id, status, waybill, carrier_status, created_at, updated_at)
                            values (:o, 'MANIFESTED', :wb, 'Manifested', :now, :now)""")
                    .param("o", order.id()).param("wb", wb).param("now", Timestamp.from(now)).update();
        });
        flag.markActive();
        return new ShipmentView(orderNumber, "MANIFESTED", wb, null);
    }

    /** The printable Delhivery label for the order's live shipment. */
    public byte[] label(String orderNumber) {
        String waybill = jdbc.sql("""
                        select s.waybill from shipments s join orders o on o.id = s.order_id
                        where o.number = :n and s.status not in ('FAILED', 'CANCELLED', 'CREATING') and s.waybill is not null""")
                .param("n", orderNumber).query(String.class).optional().orElseThrow(NotFoundException::new);
        return delhivery.label(waybill);
    }

    /** Books a Delhivery pickup at the registered warehouse. */
    public UUID schedulePickup(LocalDate date, LocalTime time, int expectedCount) {
        if (date == null || time == null || date.isBefore(LocalDate.ofInstant(clock.instant(), IST))) {
            throw new BadRequestException("pick a pickup date from today onwards");
        }
        if (expectedCount < 1) {
            throw new BadRequestException("expect at least one parcel");
        }
        String location = settings.shipping().pickupLocation();
        if (location == null || location.isBlank()) {
            throw new ShippingUnavailableException("set the delhivery pickup location first");
        }
        String pickupId = delhivery.requestPickup(location, date, time, expectedCount);
        return jdbc.sql("""
                        insert into pickup_requests (pickup_date, pickup_time, expected_count, delhivery_pickup_id)
                        values (:d, :t, :c, :p) returning id""")
                .param("d", date).param("t", time).param("c", expectedCount).param("p", pickupId)
                .query(UUID.class).single();
    }

    /**
     * Records that a shipment still waiting for pickup was cancelled (in the carrier's dashboard, or the parcel won't go):
     * MANIFESTED only. The reason is kept in {@code failure_reason}; the order can then be shipped again. Joins the caller's
     * transaction when there is one (the admin audits in it).
     */
    public ShipmentView markCancelled(String orderNumber, String reason) {
        String clean = com.daze.common.TextSanitizer.cleanRequired(reason, "reason", 200);
        Instant now = clock.instant();
        return tx.execute(status -> {
            UUID orderId = jdbc.sql("select id from orders where number = :n").param("n", orderNumber).query(UUID.class)
                    .optional().orElseThrow(NotFoundException::new);
            Live live = liveShipment(orderId, true)
                    .filter(l -> "MANIFESTED".equals(l.status()))
                    .orElseThrow(() -> new ConflictException("only a shipment that hasn't been picked up can be marked cancelled"));
            jdbc.sql("update shipments set status = 'CANCELLED', failure_reason = :r, updated_at = :now where id = :id")
                    .param("r", clean).param("now", Timestamp.from(now)).param("id", live.id()).update();
            return new ShipmentView(orderNumber, "CANCELLED", live.waybill(), clean);
        });
    }

    /** The newest 20 pickups booked with the carrier. */
    public List<PickupView> recentPickups() {
        return jdbc.sql("""
                        select id, pickup_date, pickup_time, expected_count, delhivery_pickup_id, created_at
                        from pickup_requests order by created_at desc, pickup_date desc limit 20""")
                .query((rs, i) -> new PickupView(rs.getObject("id", UUID.class), rs.getObject("pickup_date", LocalDate.class),
                        rs.getObject("pickup_time", LocalTime.class), rs.getInt("expected_count"), rs.getString("delhivery_pickup_id"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** The order's live shipment, if any (for the admin, Plan 4). */
    public Optional<ShipmentView> view(String orderNumber) {
        return jdbc.sql("""
                        select s.status, s.waybill, s.failure_reason from shipments s join orders o on o.id = s.order_id
                        where o.number = :n and s.status not in ('FAILED', 'CANCELLED') order by s.created_at desc limit 1""")
                .param("n", orderNumber)
                .query((rs, i) -> new ShipmentView(orderNumber, rs.getString("status"), rs.getString("waybill"), rs.getString("failure_reason")))
                .optional();
    }

    /**
     * An admin's refund still waiting on Razorpay may turn the order REFUNDED, so it's settled before the parcel goes. The
     * caller holds the order's row lock, which a refund request takes too, so the two can't cross. Automatic refunds
     * (of a duplicate payment) don't concern a paid order.
     */
    private void refuseWhileRefundPending(UUID orderId) {
        boolean pending = jdbc.sql("select exists (select 1 from refunds where order_id = :o and kind = 'MANUAL' and status = 'PENDING')")
                .param("o", orderId).query(Boolean.class).single();
        if (pending) {
            throw new ConflictException("settle the refund first");
        }
    }

    private Optional<Live> liveShipment(UUID orderId, boolean lock) {
        return jdbc.sql("select id, status, waybill, failure_reason, created_at from shipments where order_id = :o and status not in ('FAILED', 'CANCELLED')"
                        + (lock ? " for update" : ""))
                .param("o", orderId)
                .query((rs, i) -> new Live(rs.getObject("id", UUID.class), rs.getString("status"), rs.getString("waybill"),
                        rs.getString("failure_reason"), rs.getTimestamp("created_at").toInstant()))
                .optional();
    }

    private void markFailed(UUID shipmentId, String reason, Instant now) {
        jdbc.sql("update shipments set status = 'FAILED', failure_reason = :r, updated_at = :now where id = :id")
                .param("r", reason).param("now", Timestamp.from(now)).param("id", shipmentId).update();
    }

    private ShipmentRequest request(String orderNumber, UUID orderId, ShippingSettings s) {
        List<Line> lines = jdbc.sql("""
                        select i.product_name, i.size, i.qty, i.unit_price_paise, p.weight_grams
                        from order_items i join products p on p.id = i.product_id where i.order_id = :o order by i.product_name, i.size""")
                .param("o", orderId)
                .query((rs, i) -> new Line(rs.getString("product_name"), rs.getString("size"), rs.getInt("qty"),
                        rs.getLong("unit_price_paise"), rs.getInt("weight_grams")))
                .list();
        String desc = lines.stream().map(l -> l.name() + " " + l.size() + " x" + l.qty()).collect(Collectors.joining("; "));
        if (desc.length() > 200) {
            desc = desc.substring(0, 200);
        }
        long declared = lines.stream().mapToLong(l -> l.unitPrice() * l.qty()).sum();
        int quantity = lines.stream().mapToInt(Line::qty).sum();
        int weight = lines.stream().mapToInt(l -> l.weightGrams() * l.qty()).sum();
        String legalName = settings.business().legalName();
        String finalDesc = desc;
        return jdbc.sql("""
                        select ship_name, ship_phone, ship_line1, ship_line2, ship_city, ship_state, ship_pincode, shipping_method
                        from orders where id = :o""")
                .param("o", orderId)
                .query((rs, i) -> new ShipmentRequest(orderNumber, rs.getString("ship_name"), rs.getString("ship_phone"),
                        rs.getString("ship_line1"), rs.getString("ship_line2"), rs.getString("ship_city"), rs.getString("ship_state"),
                        rs.getString("ship_pincode"), finalDesc, declared, quantity, weight, s.packageLengthCm(), s.packageBreadthCm(),
                        s.packageHeightCm(), ShippingMethod.valueOf(rs.getString("shipping_method")), s.pickupLocation(), legalName))
                .single();
    }
}
