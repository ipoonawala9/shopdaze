package com.daze.shipment;

import static com.daze.support.Shipping.inTransit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.shipping.DelhiveryProperties;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

class DelhiveryWebhookTest extends ApiTestSupport {

    private static final String URL = "/api/webhooks/delhivery/whk_test_token_000000000000";

    @Autowired FakeDelhiveryClient delhivery;
    @Autowired ShipmentTracker tracker;

    private String waybill;

    @BeforeEach
    void shipment() {
        delhivery.reset();
        waybill = "HOOK-" + UUID.randomUUID().toString().substring(0, 8);
        UUID order = Fixtures.pendingOrder(jdbc, Fixtures.newUser(jdbc));
        jdbc.sql("insert into shipments (order_id, status, waybill) values (:o, 'MANIFESTED', :w)").param("o", order).param("w", waybill).update();
    }

    @AfterEach
    void reset() {
        delhivery.reset();
    }

    private String body(String awb, String status) {
        return "{\"Shipment\":{\"AWB\":\"" + awb + "\",\"Status\":{\"Status\":\"" + status + "\",\"StatusType\":\"DL\"}}}";
    }

    private String shipmentStatus() {
        return jdbc.sql("select status from shipments where waybill = :w").param("w", waybill).query(String.class).single();
    }

    @Test
    void wrongTokenIs404() throws Exception {
        mvc.perform(post("/api/webhooks/delhivery/not-the-token").contentType(MediaType.APPLICATION_JSON).content(body(waybill, "Delivered")))
                .andExpect(status().isNotFound());
        assertThat(delhivery.trackCalls.get()).isZero();
    }

    @Test
    void blankConfiguredTokenIs404() {
        var controller = new DelhiveryWebhookController(delhivery, tracker, jdbc, json, new DelhiveryProperties("https://x", "tok", ""));
        assertThatThrownBy(() -> controller.receive("", body(waybill, "Delivered").getBytes()))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(404));
    }

    @Test
    void webhookIgnoresPayloadAndRefetches() throws Exception {
        delhivery.tracking.put(waybill, inTransit(waybill, Instant.now()));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(waybill, "Delivered")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
        assertThat(delhivery.trackCalls.get()).isEqualTo(1);
        assertThat(shipmentStatus()).isEqualTo("IN_TRANSIT");
    }

    @Test
    void unknownWaybill200NoFetch() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body("NOT-OURS-1", "Delivered")))
                .andExpect(status().isOk());
        assertThat(delhivery.trackCalls.get()).isZero();
    }

    @Test
    void oversizedBody413() throws Exception {
        String big = "{\"pad\":\"" + "x".repeat(70 * 1024) + "\"}";
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(big)).andExpect(status().isPayloadTooLarge());
    }
}
