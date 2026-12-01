package com.daze.checkout;

import static com.daze.support.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.inventory.InventoryService;
import com.daze.support.TestBeans.FakeRazorpayClient;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

class CheckoutApiTest extends ApiTestSupport {

    @Autowired FakeRazorpayClient razorpay;
    @Autowired InventoryService inventory;
    @Autowired MutableClock clock;
    @Autowired com.daze.support.FakeDelhiveryClient delhivery;
    @Autowired com.daze.settings.SettingsService settings;
    @Autowired CacheManager caches;

    @BeforeEach
    @AfterEach
    void reset() {
        resetInventory(jdbc);
        razorpay.failNext.set(false);
        clock.reset();
    }

    static Map<String, Object> bag(String slug, String size, int qty) {
        return Map.of("items", List.of(Map.of("slug", slug, "size", size, "qty", qty)));
    }

    static Map<String, Object> placeBody(UUID key, String method) {
        Map<String, Object> m = new HashMap<>();
        m.put("idempotencyKey", key.toString());
        m.put("address", addressBody());
        m.put("saveAddress", false);
        m.put("shippingMethod", method);
        return m;
    }

    private TestClient verifiedWithBag(String slug, String size, int qty) throws Exception {
        TestClient c = verified();
        c.put("/api/account/cart", bag(slug, size, qty)).andExpect(status().isOk());
        return c;
    }

    @Test
    void undeliverablePincodeBlocksQuoteAndOrder() throws Exception {
        com.daze.support.LiveShipping.on(jdbc, settings, caches, delhivery);
        try {
            delhivery.serviceability = java.util.Optional.empty();
            TestClient c = verifiedWithBag("avocado-set", "M", 1);
            long before = jdbc.sql("select count(*) from orders").query(Long.class).single();
            c.post("/api/account/checkout/quote", Map.of("pincode", "400050"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("UNDELIVERABLE"))
                    .andExpect(jsonPath("$.pincode").value("400050"));
            c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("UNDELIVERABLE"));
            assertThat(jdbc.sql("select count(*) from orders").query(Long.class).single()).isEqualTo(before);
        } finally {
            com.daze.support.LiveShipping.off(jdbc, settings, caches, delhivery);
        }
    }

    @Test
    void quoteShowsShippingAndTotal() throws Exception {
        TestClient c = verifiedWithBag("avocado-set", "M", 2);
        c.post("/api/account/checkout/quote", Map.of("pincode", "400050"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cart.subtotal").value(254800))
                .andExpect(jsonPath("$.selectedMethod").value("STANDARD"))
                .andExpect(jsonPath("$.shippingFee").value(9900))
                .andExpect(jsonPath("$.total").value(264700))
                .andExpect(jsonPath("$.shippingOptions[1].feePaise").value(19900));
        c.post("/api/account/checkout/quote", Map.of("pincode", "400050", "shippingMethod", "EXPRESS"))
                .andExpect(jsonPath("$.total").value(274700));
    }

    @Test
    void unverifiedEmailIs403() throws Exception {
        TestClient c = signedIn();
        c.put("/api/account/cart", bag("avocado-set", "M", 1)).andExpect(status().isOk());
        c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("please confirm your email before paying"));
    }

    @Test
    void emptyBag400() throws Exception {
        verified().post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("your bag is empty"));
    }

    @Test
    void checkoutRefusesProblemLines() throws Exception {
        TestClient c = verifiedWithBag("lemonade-set", "M", 1);
        jdbc.sql("update products set status = 'ARCHIVED' where slug = 'lemonade-set'").update();
        int before = razorpay.createdReceipts.size();
        c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.cart.lines[0].problem").value("UNAVAILABLE"));
        assertThat(razorpay.createdReceipts).hasSize(before);
    }

    @Test
    void placeOrderReservesAndReturnsSession() throws Exception {
        TestClient c = verifiedWithBag("avocado-set", "M", 2);
        String body = c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(matchesPattern("^DZ-\\d{5,}$")))
                .andExpect(jsonPath("$.razorpayOrderId").value(matchesPattern("^order_TEST\\d+$")))
                .andExpect(jsonPath("$.amount").value(264700))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.keyId").value("rzp_test_dummy"))
                .andExpect(jsonPath("$.businessName").value("Dazé"))
                .andExpect(jsonPath("$.prefill.name").value("Riya Sharma"))
                .andExpect(jsonPath("$.prefill.contact").value("9284830809"))
                .andReturn().getResponse().getContentAsString();
        String number = json.readTree(body).get("orderNumber").asString();
        var order = jdbc.sql("select status, total_paise, expires_at, ship_city, packaging_name from orders where number = ?")
                .param(number).query().singleRow();
        assertThat(order.get("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(order.get("total_paise")).isEqualTo(264700L);
        assertThat(order.get("ship_city")).isEqualTo("Mumbai");
        assertThat(order.get("packaging_name")).isEqualTo("Riya");
        Instant expires = ((java.sql.Timestamp) order.get("expires_at")).toInstant();
        assertThat(Duration.between(clock.instant(), expires).toMinutes()).isBetween(14L, 15L);
        assertThat(inventory.available(List.of(variant(jdbc, "avocado-set", "M")))).containsValue(8);
        assertThat(jdbc.sql("select count(*) from order_items where order_id = (select id from orders where number = ?)")
                .param(number).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void packagingNameDefaultsAndIsCleaned() throws Exception {
        TestClient c = verifiedWithBag("avocado-set", "S", 1);
        Map<String, Object> body = placeBody(UUID.randomUUID(), "STANDARD");
        body.put("packagingName", "Riya\u0007 ✿");
        String res = c.post("/api/account/checkout", body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String number = json.readTree(res).get("orderNumber").asString();
        assertThat(jdbc.sql("select packaging_name from orders where number = ?").param(number).query(String.class).single()).isEqualTo("Riya ✿");
        Map<String, Object> tooLong = placeBody(UUID.randomUUID(), "STANDARD");
        tooLong.put("packagingName", "a".repeat(41));
        c.post("/api/account/checkout", tooLong).andExpect(status().isBadRequest());
    }

    @Test
    void sameIdempotencyKeyReturnsSameOrder() throws Exception {
        TestClient c = verifiedWithBag("vanilla-latte-mini-dress", "S", 1);
        UUID key = UUID.randomUUID();
        int before = razorpay.createdReceipts.size();
        String a = c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String b = c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(a).get("orderNumber")).isEqualTo(json.readTree(b).get("orderNumber"));
        assertThat(json.readTree(a).get("razorpayOrderId")).isEqualTo(json.readTree(b).get("razorpayOrderId"));
        assertThat(razorpay.createdReceipts.size() - before).isEqualTo(1);
        assertThat(inventory.available(List.of(variant(jdbc, "vanilla-latte-mini-dress", "S")))).containsValue(9);
    }

    @Test
    void sameKeyDifferentBodyCancelsOldOrderAndAsksToRetry() throws Exception {
        TestClient c = verifiedWithBag("avocado-set", "L", 2);
        UUID key = UUID.randomUUID();
        String first = c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String oldNumber = json.readTree(first).get("orderNumber").asString();
        c.post("/api/account/checkout", placeBody(key, "EXPRESS"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHECKOUT_CHANGED"));
        assertThat(jdbc.sql("select status from orders where number = ?").param(oldNumber).query(String.class).single()).isEqualTo("CANCELLED");
        assertThat(inventory.available(List.of(variant(jdbc, "avocado-set", "L")))).containsValue(10);
        c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "EXPRESS")).andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(2 * 127400 + 19900));
    }

    @Test
    void discountChangedBeforePayIs409() throws Exception {
        // Cherry Berry Top: MRP ₹1,199, own price ₹899; 30% off MRP is ₹839 (rounded down to whole rupees).
        TestClient c = verifiedWithBag("cherry-berry-top", "S", 1);
        UUID key = UUID.randomUUID();
        String first = c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(89900 + 9900)).andReturn().getResponse().getContentAsString();
        String oldNumber = json.readTree(first).get("orderNumber").asString();

        UUID collection = jdbc.sql("insert into collections (slug, name, discount_percent) values (:s, 'Flash Sale', 30) returning id")
                .param("s", "flash-" + UUID.randomUUID().toString().substring(0, 8)).query(UUID.class).single();
        try {
            jdbc.sql("insert into product_collections (product_id, collection_id) select id, :c from products where slug = 'cherry-berry-top'")
                    .param("c", collection).update();

            // paying the attempt that was priced before the discount: refused, the old hold released
            c.post("/api/account/checkout", placeBody(key, "STANDARD"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CHECKOUT_CHANGED"));
            assertThat(jdbc.sql("select status from orders where number = ?").param(oldNumber).query(String.class).single()).isEqualTo("CANCELLED");

            // the shopper sees the new total and pays it
            c.post("/api/account/checkout/quote", Map.of("pincode", "400050", "shippingMethod", "STANDARD")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(83900 + 9900));
            c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.amount").value(83900 + 9900));
        } finally {
            jdbc.sql("delete from collections where id = :id").param("id", collection).update();
            caches.getCacheNames().forEach(n -> caches.getCache(n).clear());
        }
    }

    @Test
    void bagChangedAfterClosingPaymentGetsANewOrder() throws Exception {
        TestClient c = verifiedWithBag("avocado-set", "XS", 1);
        UUID key = UUID.randomUUID();
        c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(status().isOk());
        c.put("/api/account/cart", bag("avocado-set", "XS", 2)).andExpect(status().isOk());
        c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(jsonPath("$.code").value("CHECKOUT_CHANGED"));
    }

    @Test
    void paidOrderWithSameKeyIsReportedAsPaidNotExpired() throws Exception {
        TestClient c = verifiedWithBag("cherry-berry-top", "L", 1);
        UUID key = UUID.randomUUID();
        String res = c.post("/api/account/checkout", placeBody(key, "STANDARD")).andReturn().getResponse().getContentAsString();
        var node = json.readTree(res);
        com.daze.support.Checkouts.pay(c, new com.daze.support.Checkouts.Placed(node.get("orderNumber").asString(),
                node.get("razorpayOrderId").asString(), node.get("amount").asLong()));
        c.post("/api/account/checkout", placeBody(key, "STANDARD"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PAID"))
                .andExpect(jsonPath("$.orderNumber").value(node.get("orderNumber").asString()));
        c.get("/api/account/checkout/" + node.get("orderNumber").asString() + "/session")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_PAID"));
    }

    @Test
    void newOrderReleasesTheShoppersOwnEarlierHold() throws Exception {
        jdbc.sql("update product_variants set stock = 1 where id = ?").param(variant(jdbc, "lemonade-set", "XS")).update();
        TestClient c = verifiedWithBag("lemonade-set", "XS", 1);
        String first = c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "EXPRESS")).andExpect(status().isOk());
        assertThat(jdbc.sql("select status from orders where number = ?").param(json.readTree(first).get("orderNumber").asString())
                .query(String.class).single()).isEqualTo("CANCELLED");
    }

    @Test
    void retriesWithTheSameKeyDontUseUpTheRateLimit() throws Exception {
        TestClient c = verifiedWithBag("vanilla-latte-mini-dress", "L", 1);
        UUID key = UUID.randomUUID();
        for (int i = 0; i < 12; i++) {
            c.post("/api/account/checkout", placeBody(key, "STANDARD")).andExpect(status().isOk());
        }
    }

    @Test
    void concurrentDoubleSubmitWithSameKeyMakesOneOrder() throws Exception {
        TestClient c = verifiedWithBag("rosie-sip-mini-dress", "L", 1);
        UUID key = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<String> a = pool.submit(() -> { start.await(); return c.post("/api/account/checkout", placeBody(key, "STANDARD")).andReturn().getResponse().getContentAsString(); });
            Future<String> b = pool.submit(() -> { start.await(); return c.post("/api/account/checkout", placeBody(key, "STANDARD")).andReturn().getResponse().getContentAsString(); });
            start.countDown();
            assertThat(json.readTree(a.get()).get("orderNumber")).isEqualTo(json.readTree(b.get()).get("orderNumber"));
        }
        assertThat(inventory.available(List.of(variant(jdbc, "rosie-sip-mini-dress", "L")))).containsValue(9);
    }

    @Test
    void lastUnitGoesToOneShopper() throws Exception {
        jdbc.sql("update product_variants set stock = 1 where id = ?").param(variant(jdbc, "lemonade-set", "M")).update();
        TestClient a = verifiedWithBag("lemonade-set", "M", 1);
        TestClient b = verifiedWithBag("lemonade-set", "M", 1);
        TestClient loser;
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> fa = pool.submit(() -> { start.await(); return a.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD")).andReturn().getResponse().getStatus(); });
            Future<Integer> fb = pool.submit(() -> { start.await(); return b.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD")).andReturn().getResponse().getStatus(); });
            start.countDown();
            int sa = fa.get(), sb = fb.get();
            assertThat(List.of(sa, sb)).containsExactlyInAnyOrder(200, 409);
            loser = sa == 409 ? a : b;
        }
        // The winner's hold now covers the only unit, so the loser's fresh attempt sees it sold out.
        // (The winner retrying would replace their own pending order, so only the loser is checked.)
        loser.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.cart.lines[0].problem").value("SOLD_OUT"));
    }

    @Test
    void reservationShortfallIs409WithShortfalls() throws Exception {
        TestClient c = verifiedWithBag("lemonade-set", "L", 2);
        UUID other = pendingOrder(jdbc, newUser(jdbc));
        jdbc.sql("insert into stock_reservations (order_id, variant_id, qty, expires_at) values (?, ?, 9, now() + interval '10 minutes')")
                .params(other, variant(jdbc, "lemonade-set", "L")).update();
        // The bag shows ONLY_N_LEFT first; with a race between bag check and reserve the reserve step answers instead.
        c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD")).andExpect(status().isConflict());
    }

    @Test
    void razorpayFailureReleasesStock() throws Exception {
        TestClient c = verifiedWithBag("rosie-sip-mini-dress", "M", 2);
        razorpay.failNext.set(true);
        c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("payments are temporarily unavailable — please try again shortly"));
        assertThat(inventory.available(List.of(variant(jdbc, "rosie-sip-mini-dress", "M")))).containsValue(10);
        assertThat(jdbc.sql("select count(*) from orders o join users u on u.id = o.user_id where o.status = 'CANCELLED' and o.ship_city = 'Mumbai'")
                .query(Long.class).single()).isPositive();
    }

    @Test
    void othersAddressIs404() throws Exception {
        TestClient owner = verified();
        String saved = owner.post("/api/account/addresses", addressBody()).andReturn().getResponse().getContentAsString();
        String addressId = json.readTree(saved).get("id").asString();
        TestClient c = verifiedWithBag("avocado-set", "L", 1);
        Map<String, Object> body = placeBody(UUID.randomUUID(), "STANDARD");
        body.remove("address");
        body.put("addressId", addressId);
        c.post("/api/account/checkout", body).andExpect(status().isNotFound());
    }

    @Test
    void savedAddressAndSaveToBook() throws Exception {
        TestClient c = verifiedWithBag("avocado-set", "XS", 1);
        Map<String, Object> body = placeBody(UUID.randomUUID(), "EXPRESS");
        body.put("saveAddress", true);
        c.post("/api/account/checkout", body).andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(127400 + 19900));
        c.get("/api/account/addresses").andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void sessionReturnsWhilePendingAnd410AfterExpiry() throws Exception {
        TestClient c = verifiedWithBag("cherry-berry-top", "M", 1);
        String res = c.post("/api/account/checkout", placeBody(UUID.randomUUID(), "STANDARD")).andReturn().getResponse().getContentAsString();
        String number = json.readTree(res).get("orderNumber").asString();
        c.get("/api/account/checkout/" + number + "/session").andExpect(status().isOk()).andExpect(jsonPath("$.orderNumber").value(number));
        signedIn().get("/api/account/checkout/" + number + "/session").andExpect(status().isNotFound());
        clock.advance(Duration.ofMinutes(16));
        c.get("/api/account/checkout/" + number + "/session")
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.detail").value("this checkout has expired — your bag is still saved"));
    }
}
