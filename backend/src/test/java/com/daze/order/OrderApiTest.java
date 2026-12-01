package com.daze.order;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderApiTest extends ApiTestSupport {

    @Autowired com.daze.shipment.ShipmentService shipments;
    @Autowired com.daze.shipment.ShipmentTracker tracker;
    @Autowired com.daze.support.FakeDelhiveryClient delhivery;
    @Autowired com.daze.settings.SettingsService settings;
    @Autowired org.springframework.cache.CacheManager caches;
    @Autowired OrderExpiryJob expiry;
    @Autowired OrderExpiryFlag flag;
    @Autowired MutableClock clock;

    @BeforeEach
    @AfterEach
    void reset() {
        clock.reset();
        Fixtures.resetInventory(jdbc);
    }

    @Test
    void listShowsPaidOrdersNewestFirstAndHidesExpired() throws Exception {
        TestClient c = verified();
        var first = Checkouts.place(c, json, "avocado-set", "M", 1);
        Checkouts.pay(c, first);
        var abandoned = Checkouts.place(c, json, "lemonade-set", "S", 1);
        clock.advance(Duration.ofMinutes(16));
        flag.markPending();
        expiry.run();
        clock.advance(Duration.ofMinutes(1));
        var second = Checkouts.place(c, json, "cherry-berry-top", "S", 2);
        Checkouts.pay(c, second);
        c.get("/api/account/orders")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].number").value(second.number()))
                .andExpect(jsonPath("$[0].statusLabel").value("confirmed"))
                .andExpect(jsonPath("$[0].itemCount").value(2))
                .andExpect(jsonPath("$[0].firstImage").value("/products/cherry-berry-top/1.webp"))
                .andExpect(jsonPath("$[1].number").value(first.number()))
                .andExpect(jsonPath("$[*].number").value(not(hasItem(abandoned.number()))));
    }

    @Test
    void noTrackingBeforeShipment() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
        Checkouts.pay(c, placed);
        c.get("/api/account/orders/" + placed.number()).andExpect(status().isOk()).andExpect(jsonPath("$.tracking").doesNotExist());
    }

    @Test
    void detailIncludesTrackingAfterShipment() throws Exception {
        com.daze.support.LiveShipping.on(jdbc, settings, caches, delhivery);
        try {
            TestClient c = verified();
            var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
            Checkouts.pay(c, placed);
            String waybill = shipments.create(placed.number()).waybill();
            tracker.apply(com.daze.support.Shipping.inTransit(waybill, java.time.Instant.parse("2026-12-02T08:35:10Z")));
            c.get("/api/account/orders/" + placed.number())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.statusLabel").value("on its way"))
                    .andExpect(jsonPath("$.tracking.status").value("IN_TRANSIT"))
                    .andExpect(jsonPath("$.tracking.statusLabel").value("on its way"))
                    .andExpect(jsonPath("$.tracking.waybill").value(waybill))
                    .andExpect(jsonPath("$.tracking.shippedAt").value("2026-12-02T08:35:10Z"))
                    .andExpect(jsonPath("$.tracking.events[0].location").value("Mumbai_Hub (Maharashtra)"));
        } finally {
            com.daze.support.LiveShipping.off(jdbc, settings, caches, delhivery);
        }
    }

    @Test
    void listShowsShipmentLabel() throws Exception {
        com.daze.support.LiveShipping.on(jdbc, settings, caches, delhivery);
        try {
            TestClient c = verified();
            var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
            Checkouts.pay(c, placed);
            String waybill = shipments.create(placed.number()).waybill();
            tracker.apply(com.daze.support.Shipping.delivered(waybill, java.time.Instant.now()));
            c.get("/api/account/orders").andExpect(jsonPath("$[0].statusLabel").value("delivered"));
        } finally {
            com.daze.support.LiveShipping.off(jdbc, settings, caches, delhivery);
        }
    }

    @Test
    void refundedShippedOrderShowsRefundedToCustomer() throws Exception {
        com.daze.support.LiveShipping.on(jdbc, settings, caches, delhivery);
        try {
            TestClient c = verified();
            var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
            Checkouts.pay(c, placed);
            String waybill = shipments.create(placed.number()).waybill();
            tracker.apply(com.daze.support.Shipping.inTransit(waybill, java.time.Instant.now()));
            c.get("/api/account/orders/" + placed.number()).andExpect(jsonPath("$.statusLabel").value("on its way"));
            jdbc.sql("update orders set status = 'REFUNDED' where number = ?").param(placed.number()).update();
            c.get("/api/account/orders").andExpect(jsonPath("$[0].statusLabel").value("refunded"));
            c.get("/api/account/orders/" + placed.number())
                    .andExpect(jsonPath("$.statusLabel").value("refunded"))
                    .andExpect(jsonPath("$.tracking.status").value("IN_TRANSIT"));
            jdbc.sql("update orders set status = 'NEEDS_ATTENTION' where number = ?").param(placed.number()).update();
            c.get("/api/account/orders").andExpect(jsonPath("$[0].statusLabel").value("we're looking into it"));
            c.get("/api/account/orders/" + placed.number()).andExpect(jsonPath("$.statusLabel").value("we're looking into it"));
        } finally {
            com.daze.support.LiveShipping.off(jdbc, settings, caches, delhivery);
        }
    }

    @Test
    void detailMatchesOrder() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 2, "Riya ✿");
        c.get("/api/account/orders/" + placed.number())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.canRetryPayment").value(true))
                .andExpect(jsonPath("$.receiptAvailable").value(false));
        Checkouts.pay(c, placed);
        c.get("/api/account/orders/" + placed.number())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.statusLabel").value("confirmed"))
                .andExpect(jsonPath("$.items[0].name").value("Avocado Set"))
                .andExpect(jsonPath("$.items[0].size").value("M"))
                .andExpect(jsonPath("$.items[0].qty").value(2))
                .andExpect(jsonPath("$.items[0].lineTotal").value(254800))
                .andExpect(jsonPath("$.subtotal").value(254800))
                .andExpect(jsonPath("$.shipping").value(9900))
                .andExpect(jsonPath("$.total").value(264700))
                .andExpect(jsonPath("$.packagingName").value("Riya ✿"))
                .andExpect(jsonPath("$.shipTo.city").value("Mumbai"))
                .andExpect(jsonPath("$.shippingMethod").value("STANDARD"))
                .andExpect(jsonPath("$.receiptAvailable").value(true))
                .andExpect(jsonPath("$.canRetryPayment").value(false));
    }

    @Test
    void othersOrder404() throws Exception {
        var placed = Checkouts.place(verified(), json, "avocado-set", "S", 1);
        verified().get("/api/account/orders/" + placed.number()).andExpect(status().isNotFound());
        verified().get("/api/account/orders/not-a-number").andExpect(status().isNotFound());
        client().get("/api/account/orders").andExpect(status().isUnauthorized());
    }

    @Test
    void receiptPdfForPaidOrder() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "vanilla-latte-mini-dress", "L", 1);
        Checkouts.pay(c, placed);
        c.get("/api/account/orders/" + placed.number() + "/receipt.pdf")
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("daze-receipt-" + placed.number() + ".pdf")))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(result -> {
                    byte[] pdf = result.getResponse().getContentAsByteArray();
                    if (!new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-")) {
                        throw new AssertionError("not a PDF");
                    }
                });
    }

    @Test
    void refundedOrderHasNoReceipt() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "vanilla-latte-mini-dress", "M", 1);
        Checkouts.pay(c, placed);
        jdbc.sql("update orders set status = 'REFUNDED' where number = ?").param(placed.number()).update();
        c.get("/api/account/orders/" + placed.number()).andExpect(jsonPath("$.receiptAvailable").value(false));
        c.get("/api/account/orders/" + placed.number() + "/receipt.pdf").andExpect(status().isNotFound());
    }

    @Test
    void receiptNotAvailableWhilePending404() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "vanilla-latte-mini-dress", "XS", 1);
        c.get("/api/account/orders/" + placed.number() + "/receipt.pdf").andExpect(status().isNotFound());
    }
}
