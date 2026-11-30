package com.daze.shipment;

import static com.daze.support.Shipping.inTransit;
import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.shipping.DelhiveryProperties;
import com.daze.shipping.ShippingUnavailableException;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TrackingPollJobTest extends ApiTestSupport {

    @Autowired TrackingPollJob job;
    @Autowired ShipmentTracker tracker;
    @Autowired ActiveShipmentsFlag flag;
    @Autowired FakeDelhiveryClient delhivery;

    @BeforeEach
    void quiet() {
        delhivery.reset();
        // Other test classes leave shipments behind; park them so this class sees only its own.
        jdbc.sql("update shipments set status = 'CANCELLED' where status in ('MANIFESTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY')").update();
        flag.markActive();
    }

    @AfterEach
    void reset() {
        delhivery.reset();
    }

    private String shipment(String waybill, String status) {
        UUID order = Fixtures.pendingOrder(jdbc, Fixtures.newUser(jdbc));
        jdbc.sql("insert into shipments (order_id, status, waybill) values (:o, :s, :w)")
                .param("o", order).param("s", status).param("w", waybill).update();
        return waybill;
    }

    private String status(String waybill) {
        return jdbc.sql("select status from shipments where waybill = :w").param("w", waybill).query(String.class).single();
    }

    private static String wb(String prefix, int i) {
        return prefix + String.format("%02d", i) + "-" + UUID.randomUUID().toString().substring(0, 6);
    }

    @Test
    void skipsWhenUnconfigured() {
        shipment(wb("UNCONF", 1), "MANIFESTED");
        TrackingPollJob unconfigured = new TrackingPollJob(jdbc, delhivery, tracker, flag, new DelhiveryProperties("https://x", "", ""));
        assertThat(unconfigured.run()).isEqualTo(TrackingPollJob.Result.SKIPPED);
        assertThat(delhivery.trackCalls.get()).isZero();
    }

    @Test
    void skipsWhenFlagClear() {
        shipment(wb("FLAG", 1), "MANIFESTED");
        flag.clear();
        assertThat(job.run()).isEqualTo(TrackingPollJob.Result.SKIPPED);
        assertThat(delhivery.trackCalls.get()).isZero();
    }

    @Test
    void pollsOnlyActiveShipments() {
        String moving = shipment(wb("ACT", 1), "IN_TRANSIT");
        String done = shipment(wb("DONE", 1), "DELIVERED");
        assertThat(job.run()).isEqualTo(TrackingPollJob.Result.RAN);
        List<String> polled = delhivery.trackedBatches.stream().flatMap(List::stream).toList();
        assertThat(polled).contains(moving).doesNotContain(done);
    }

    @Test
    void clearsFlagWhenNothingActive() {
        shipment(wb("ONLY", 1), "DELIVERED");
        job.run();
        assertThat(flag.isActive()).isFalse();
    }

    @Test
    void chunkFailureDoesNotStopOthers() {
        String prefix = "CHUNK" + UUID.randomUUID().toString().substring(0, 4);
        List<String> waybills = new java.util.ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            String w = shipment(prefix + String.format("%02d", i), "MANIFESTED");
            waybills.add(w);
            delhivery.tracking.put(w, inTransit(w, Instant.now()));
        }
        delhivery.trackFailure = new ShippingUnavailableException();
        delhivery.trackFailuresRemaining = 1;
        assertThat(job.run()).isEqualTo(TrackingPollJob.Result.RAN);
        assertThat(delhivery.trackCalls.get()).isEqualTo(2);
        assertThat(status(waybills.get(0))).isEqualTo("MANIFESTED");
        assertThat(status(waybills.get(29))).isEqualTo("IN_TRANSIT");
        assertThat(flag.isActive()).isTrue();
    }
}
