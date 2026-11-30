package com.daze.exchange;

import com.daze.ApiTestSupport;
import com.daze.settings.SettingsService;
import com.daze.shipment.ShipmentService;
import com.daze.shipment.ShipmentTracker;
import com.daze.support.Checkouts;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import com.daze.support.LiveShipping;
import com.daze.support.Shipping;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

/** A delivered order (Avocado Set M ×2) ready for exchange tests. */
abstract class ExchangeTestSupport extends ApiTestSupport {

    @Autowired ShipmentService shipments;
    @Autowired ShipmentTracker tracker;
    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;
    @Autowired MutableClock clock;

    TestClient customer;
    String email;
    String number;
    String itemId;

    @BeforeEach
    void deliveredOrder() throws Exception {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        LiveShipping.on(jdbc, settings, caches, delhivery);
        customer = verified();
        email = Checkouts.email(customer, json);
        number = deliver(customer, "avocado-set", "M", 2);
        itemId = json.readTree(customer.get("/api/account/orders/" + number).andReturn().getResponse().getContentAsString())
                .path("items").get(0).path("id").asString();
    }

    @AfterEach
    void cleanUp() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
        Fixtures.resetInventory(jdbc);
        clock.reset();
    }

    /** Places, pays, ships and delivers an order (delivered "now" on the test clock). */
    String deliver(TestClient c, String slug, String size, int qty) throws Exception {
        var placed = Checkouts.place(c, json, slug, size, qty);
        Checkouts.pay(c, placed);
        deliverExisting(placed.number());
        return placed.number();
    }

    void deliverExisting(String orderNumber) {
        String waybill = shipments.create(orderNumber).waybill();
        tracker.apply(Shipping.delivered(waybill, clock.instant()));
    }

    static Map<String, Object> body(String itemId, String size, int qty, String reason) {
        Map<String, Object> m = new HashMap<>();
        m.put("itemId", itemId);
        m.put("size", size);
        m.put("qty", qty);
        m.put("reason", reason);
        return m;
    }

    int stock(String slug, String size) {
        return jdbc.sql("select stock from product_variants where id = ?").param(Fixtures.variant(jdbc, slug, size)).query(Integer.class).single();
    }
}
