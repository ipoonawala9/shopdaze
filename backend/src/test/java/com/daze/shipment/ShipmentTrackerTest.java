package com.daze.shipment;

import static com.daze.support.Shipping.delivered;
import static com.daze.support.Shipping.inTransit;
import static com.daze.support.Shipping.outForDelivery;
import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import com.daze.settings.SettingsService;
import com.daze.support.Checkouts;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import com.daze.support.LiveShipping;
import com.daze.support.TestClient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import tools.jackson.databind.JsonNode;

class ShipmentTrackerTest extends ApiTestSupport {

    @Autowired ShipmentService shipments;
    @Autowired ShipmentTracker tracker;
    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;
    @Autowired LoggingEmailSender emails;

    private String email;
    private String number;
    private String waybill;

    @BeforeEach
    void shipped() throws Exception {
        Fixtures.resetInventory(jdbc);
        LiveShipping.on(jdbc, settings, caches, delhivery);
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
        Checkouts.pay(c, placed);
        number = placed.number();
        email = Checkouts.email(c, json);
        waybill = shipments.create(number).waybill();
    }

    @AfterEach
    void flat() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
        Fixtures.resetInventory(jdbc);
    }

    private String status() {
        return jdbc.sql("select status from shipments where waybill = :w").param("w", waybill).query(String.class).single();
    }

    private Instant deliveredAt() {
        return jdbc.sql("select delivered_at from shipments where waybill = :w").param("w", waybill)
                .query((rs, i) -> rs.getTimestamp(1).toInstant()).single();
    }

    @Test
    void inTransitSendsShippedEmailOnce() {
        Instant t = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        assertThat(tracker.apply(inTransit(waybill, t))).isTrue();
        tracker.apply(inTransit(waybill, t));
        assertThat(status()).isEqualTo("IN_TRANSIT");
        assertThat(emails.count(email, "is on its way")).isEqualTo(1);
        EmailMessage m = emails.latestTo(email).orElseThrow();
        assertThat(m.subject()).isEqualTo("your dazé order " + number + " is on its way ✿");
        assertThat(m.html()).contains(waybill, "http://localhost:3000/orders/" + number);
    }

    @Test
    void deliveredSendsDeliveredEmailWithDeadline() {
        Instant t = Instant.parse("2026-12-01T13:10:00Z"); // 6:40 pm IST
        tracker.apply(delivered(waybill, t));
        assertThat(status()).isEqualTo("DELIVERED");
        assertThat(deliveredAt()).isEqualTo(t);
        EmailMessage m = emails.latestTo(email).orElseThrow();
        assertThat(m.subject()).isEqualTo("your dazé order " + number + " has arrived ✿");
        assertThat(m.html()).contains("3 dec, 6:40 pm");
        assertThat(m.text()).contains("3 dec, 6:40 pm");
    }

    @Test
    void statusNeverMovesBackwards() {
        Instant t = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        tracker.apply(delivered(waybill, t));
        Instant at = deliveredAt();
        tracker.apply(inTransit(waybill, t.minusSeconds(3600)));
        assertThat(status()).isEqualTo("DELIVERED");
        assertThat(deliveredAt()).isEqualTo(at);
    }

    @Test
    void repeatedSnapshotSendsEachEmailOnce() {
        Instant t = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        tracker.apply(inTransit(waybill, t));
        tracker.apply(outForDelivery(waybill, t.plusSeconds(60)));
        tracker.apply(delivered(waybill, t.plusSeconds(120)));
        tracker.apply(delivered(waybill, t.plusSeconds(120)));
        assertThat(emails.count(email, "is on its way")).isEqualTo(1);
        assertThat(emails.count(email, "has arrived")).isEqualTo(1);
        assertThat(jdbc.sql("select out_for_delivery_at is not null and shipped_at is not null from shipments where waybill = :w")
                .param("w", waybill).query(Boolean.class).single()).isTrue();
    }

    @Test
    void jumpStraightToDeliveredSendsOnlyDelivered() {
        tracker.apply(delivered(waybill, Instant.now()));
        tracker.apply(inTransit(waybill, Instant.now()));
        assertThat(emails.count(email, "is on its way")).isZero();
        assertThat(emails.count(email, "has arrived")).isEqualTo(1);
    }

    @Test
    void eventsDedupedNewestFirst() {
        Instant t = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        tracker.apply(inTransit(waybill, t));
        tracker.apply(outForDelivery(waybill, t.plusSeconds(60)));
        tracker.apply(inTransit(waybill, t));
        JsonNode events = json.readTree(jdbc.sql("select events::text from shipments where waybill = :w").param("w", waybill)
                .query(String.class).single());
        assertThat(events.size()).isEqualTo(2);
        assertThat(events.get(0).path("status").asString()).isEqualTo("Dispatched");
        assertThat(events.get(1).path("status").asString()).isEqualTo("In Transit");
        assertThat(events.get(0).path("location").asString()).isEqualTo("Mumbai_Hub (Maharashtra)");
    }

    @Test
    void unknownWaybillIsIgnored() {
        assertThat(tracker.apply(inTransit("NOPE-0000", Instant.now()))).isFalse();
    }

    @Test
    void emailSentOutsideTransaction() {
        int before = emails.sentInTransaction();
        tracker.apply(inTransit(waybill, Instant.now()));
        tracker.apply(delivered(waybill, Instant.now()));
        assertThat(emails.sentInTransaction()).isEqualTo(before);
    }
}
