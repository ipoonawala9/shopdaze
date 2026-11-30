package com.daze.shipment;

import static com.daze.support.Shipping.inTransit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.settings.SettingsService;
import com.daze.support.Checkouts;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import com.daze.support.LiveShipping;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

class TrackingApiTest extends ApiTestSupport {

    @Autowired ShipmentService shipments;
    @Autowired ShipmentTracker tracker;
    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;
    @Autowired MutableClock clock;

    private String number;
    private String email;

    @BeforeEach
    void order() throws Exception {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        LiveShipping.on(jdbc, settings, caches, delhivery);
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "lemonade-set", "M", 1);
        Checkouts.pay(c, placed);
        number = placed.number();
        email = Checkouts.email(c, json);
    }

    @AfterEach
    void reset() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
        Fixtures.resetInventory(jdbc);
        clock.reset();
    }

    private void ship() {
        String waybill = shipments.create(number).waybill();
        tracker.apply(inTransit(waybill, Instant.now()));
    }

    @Test
    void trackByNumberAndEmail() throws Exception {
        ship();
        client().post("/api/track", Map.of("orderNumber", number, "email", email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(number))
                .andExpect(jsonPath("$.statusLabel").value("on its way"))
                .andExpect(jsonPath("$.deliveryCity").value("Mumbai"))
                .andExpect(jsonPath("$.tracking.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.tracking.events[0].status").value("In Transit"));
    }

    @Test
    void untrackedOrderHasNullTracking() throws Exception {
        client().post("/api/track", Map.of("orderNumber", number, "email", email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusLabel").value("confirmed"))
                .andExpect(jsonPath("$.tracking").doesNotExist());
    }

    @Test
    void emailAndNumberAreNormalised() throws Exception {
        client().post("/api/track", Map.of("orderNumber", " " + number.toLowerCase() + " ", "email", "  " + email.toUpperCase()))
                .andExpect(status().isOk());
    }

    @Test
    void wrongEmailLooksLikeMissingOrder() throws Exception {
        String wrong = client().post("/api/track", Map.of("orderNumber", number, "email", "someone@else.com"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String missing = client().post("/api/track", Map.of("orderNumber", "DZ-99999999", "email", email))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(wrong).get("detail")).isEqualTo(json.readTree(missing).get("detail"));
        assertThat(json.readTree(wrong).get("detail").asString()).isEqualTo("we couldn't find an order with those details");
    }

    @Test
    void responseHasNoAddressOrPhone() throws Exception {
        ship();
        String body = client().post("/api/track", Map.of("orderNumber", number, "email", email))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("line1", "phone", "items", "9284830809", "Rose Villa");
    }

    @Test
    void expiredOrderNotFound() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "S", 1);
        jdbc.sql("update orders set status = 'EXPIRED' where number = :n").param("n", placed.number()).update();
        client().post("/api/track", Map.of("orderNumber", placed.number(), "email", Checkouts.email(c, json)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rateLimited() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 10; i++) {
            c.post("/api/track", Map.of("orderNumber", number, "email", email)).andExpect(status().isOk());
        }
        c.post("/api/track", Map.of("orderNumber", number, "email", email)).andExpect(status().isTooManyRequests());
    }
}
