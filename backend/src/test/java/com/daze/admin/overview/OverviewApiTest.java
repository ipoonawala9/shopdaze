package com.daze.admin.overview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.support.AdminTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.TestClient;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class OverviewApiTest extends AdminTestSupport {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private TestClient admin;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        // a clean slate for the numbers under test
        jdbc.sql("delete from refunds").update();
        jdbc.sql("delete from exchange_requests").update();
        jdbc.sql("delete from order_notes").update();
        jdbc.sql("delete from shipments").update();
        jdbc.sql("delete from payments").update();
        jdbc.sql("update orders set exchange_of = null").update();
        jdbc.sql("delete from orders").update();
        jdbc.sql("delete from events").update();
        String email = uniqueAdminEmail();
        admin = signInAdmin(email, ADMIN_PASSWORD, createAdmin(email, ADMIN_PASSWORD));
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from stock_reservations").update();
        jdbc.sql("delete from orders where number = 'DZ-LOWSTOCK'").update();
        Fixtures.resetInventory(jdbc);
        clock.reset();
    }

    private JsonNode overview() throws Exception {
        return json.readTree(admin.get("/api/admin/overview").andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String paid(String slug, String size, int qty) throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, slug, size, qty);
        Checkouts.pay(c, placed);
        return placed.number();
    }

    private void paidAt(String number, Instant at) {
        jdbc.sql("update orders set paid_at = :t where number = :n").param("t", Timestamp.from(at)).param("n", number).update();
    }

    private long total(String number) {
        return jdbc.sql("select total_paise from orders where number = :n").param("n", number).query(Long.class).single();
    }

    @Test
    void revenueWindowsUseIndiaMidnight() throws Exception {
        Instant now = clock.instant();
        Instant midnight = now.atZone(IST).toLocalDate().atStartOfDay(IST).toInstant();
        String before = paid("avocado-set", "M", 1);
        String after = paid("lemonade-set", "S", 1);
        String lastWeek = paid("cherry-berry-top", "S", 1);
        String old = paid("avocado-set", "L", 1);
        paidAt(before, midnight.minus(Duration.ofMinutes(10)));   // 23:50 yesterday
        paidAt(after, midnight.plus(Duration.ofMinutes(10)));     // 00:10 today
        paidAt(lastWeek, midnight.minus(Duration.ofDays(6)).plus(Duration.ofHours(1)));
        paidAt(old, midnight.minus(Duration.ofDays(29)).minus(Duration.ofMinutes(1))); // just outside the last 30 days

        JsonNode r = overview().path("revenue");
        assertThat(r.path("today").path("orders").asInt()).isEqualTo(1);
        assertThat(r.path("today").path("grossPaise").asLong()).isEqualTo(total(after));
        assertThat(r.path("last7Days").path("orders").asInt()).isEqualTo(3);
        assertThat(r.path("last7Days").path("grossPaise").asLong()).isEqualTo(total(after) + total(before) + total(lastWeek));
        assertThat(r.path("last30Days").path("orders").asInt()).isEqualTo(3);

        // refunds count in the window they were made
        UUID order = jdbc.sql("select id from orders where number = :n").param("n", before).query(UUID.class).single();
        String payment = jdbc.sql("select razorpay_payment_id from orders where id = :id").param("id", order).query(String.class).single();
        jdbc.sql("""
                insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind, created_at)
                values (:o, :p, 7000, 'x', 'SUCCEEDED', 'MANUAL', :t)""")
                .param("o", order).param("p", payment).param("t", Timestamp.from(midnight.minus(Duration.ofMinutes(5)))).update();
        r = overview().path("revenue");
        assertThat(r.path("today").path("refundedPaise").asLong()).isZero();
        assertThat(r.path("last7Days").path("refundedPaise").asLong()).isEqualTo(7000);
        assertThat(r.path("last30Days").path("refundedPaise").asLong()).isEqualTo(7000);
    }

    @Test
    void lowStockCountsHolds() throws Exception {
        UUID m = Fixtures.variant(jdbc, "avocado-set", "M");
        UUID l = Fixtures.variant(jdbc, "avocado-set", "L");
        jdbc.sql("update product_variants set stock = 5").update();
        jdbc.sql("update product_variants set stock = 2 where id = :id").param("id", m).update();
        jdbc.sql("update product_variants set stock = 3 where id = :id").param("id", l).update();
        // an open hold of 2 on L leaves 1 free; an expired hold on M is ignored
        UUID order = jdbc.sql("""
                        insert into orders (number, user_id, status, subtotal_paise, shipping_paise, total_paise, shipping_method, packaging_name,
                          contact_email, ship_name, ship_phone, ship_line1, ship_city, ship_state, ship_pincode, idempotency_key, expires_at)
                        values ('DZ-LOWSTOCK', :u, 'PENDING_PAYMENT', 100, 0, 100, 'STANDARD', 'x', 'a@b.c', 'n', '9999999999', 'l', 'c', 's',
                          '400001', gen_random_uuid(), now() + interval '1 hour') returning id""")
                .param("u", Fixtures.newUser(jdbc)).query(UUID.class).single();
        jdbc.sql("insert into stock_reservations (order_id, variant_id, qty, expires_at) values (:o, :v, 2, :e)")
                .param("o", order).param("v", l).param("e", Timestamp.from(clock.instant().plus(Duration.ofHours(1)))).update();
        jdbc.sql("insert into stock_reservations (order_id, variant_id, qty, expires_at) values (:o, :v, 3, :e)")
                .param("o", order).param("v", m).param("e", Timestamp.from(clock.instant().minus(Duration.ofHours(1)))).update();
        jdbc.sql("update products set status = 'DRAFT' where slug = 'lemonade-set'").update();
        jdbc.sql("update product_variants set stock = 0 where product_id = (select id from products where slug = 'lemonade-set')").update();

        JsonNode low = overview().path("lowStock");
        assertThat(low.size()).isEqualTo(2); // the draft product's sold-out sizes don't show
        assertThat(low.get(0).path("slug").asString()).isEqualTo("avocado-set");
        assertThat(low.get(0).path("size").asString()).isEqualTo("L");
        assertThat(low.get(0).path("free").asInt()).isEqualTo(1);
        assertThat(low.get(0).path("productName").asString()).isNotBlank();
        assertThat(low.get(1).path("size").asString()).isEqualTo("M");
        assertThat(low.get(1).path("free").asInt()).isEqualTo(2);
    }

    @Test
    void topProductsLast30Days() throws Exception {
        Instant midnight = clock.instant().atZone(IST).toLocalDate().atStartOfDay(IST).toInstant();
        String a1 = paid("avocado-set", "M", 3);
        String a2 = paid("avocado-set", "L", 1);
        paid("cherry-berry-top", "S", 2);
        String c = paid("lemonade-set", "S", 5);
        paidAt(c, midnight.minus(Duration.ofDays(45)));
        // the prices stored on the order lines win over today's
        jdbc.sql("update products set sale_price_paise = sale_price_paise + 1000, mrp_paise = mrp_paise + 1000").update();
        long expectedA = jdbc.sql("select sum(i.line_total_paise) from order_items i join orders o on o.id = i.order_id where o.number in (:a, :b)")
                .param("a", a1).param("b", a2).query(Long.class).single();

        JsonNode top;
        try {
            top = overview().path("topProducts");
        } finally {
            jdbc.sql("update products set sale_price_paise = sale_price_paise - 1000, mrp_paise = mrp_paise - 1000").update();
        }
        assertThat(top.size()).isEqualTo(2);
        assertThat(top.get(0).path("slug").asString()).isEqualTo("avocado-set");
        assertThat(top.get(0).path("qty").asInt()).isEqualTo(4);
        assertThat(top.get(0).path("revenuePaise").asLong()).isEqualTo(expectedA);
        assertThat(top.get(0).path("name").asString()).isNotBlank();
        assertThat(top.get(1).path("slug").asString()).isEqualTo("cherry-berry-top");
        assertThat(top.get(1).path("qty").asInt()).isEqualTo(2);
    }

    @Test
    void countsAndStatuses() throws Exception {
        String one = paid("avocado-set", "M", 1);
        paid("cherry-berry-top", "S", 1);
        jdbc.sql("update orders set status = 'NEEDS_ATTENTION' where number = :n").param("n", one).update();
        JsonNode o = overview();
        assertThat(o.path("ordersByStatus").path("PAID").asInt()).isEqualTo(1);
        assertThat(o.path("ordersByStatus").path("NEEDS_ATTENTION").asInt()).isEqualTo(1);
        assertThat(o.path("ordersByStatus").path("EXPIRED").asInt()).isZero();
        assertThat(o.path("toPack").asInt()).isEqualTo(1);
        assertThat(o.path("needsAttention").asInt()).isEqualTo(1);
        assertThat(o.path("exchangesWaiting").asInt()).isZero();
        assertThat(o.path("pendingRefunds").asInt()).isZero();

        // pending refunds counts orders, like the list it opens: two pending rows on one order are one
        for (String kind : new String[] {"MANUAL", "AUTO"}) {
            jdbc.sql("""
                            insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind)
                            select id, razorpay_payment_id, 1000, 'x', 'PENDING', :k from orders where number = :n""")
                    .param("k", kind).param("n", one).update();
        }
        assertThat(overview().path("pendingRefunds").asInt()).isEqualTo(1);
    }

    @Test
    void funnelCountsDistinctActors() throws Exception {
        java.util.UUID avocado = jdbc.sql("select id from products where slug = 'avocado-set'").query(java.util.UUID.class).single();
        java.util.UUID lemonade = jdbc.sql("select id from products where slug = 'lemonade-set'").query(java.util.UUID.class).single();
        java.util.UUID browser = java.util.UUID.randomUUID(), other = java.util.UUID.randomUUID(), stale = java.util.UUID.randomUUID();
        java.util.UUID user = Fixtures.newUser(jdbc);
        String insert = "insert into events (user_id, anon_id, type, product_id, created_at) values (?, ?, ?, ?, ?)";
        java.sql.Timestamp now = java.sql.Timestamp.from(clock.instant());
        jdbc.sql(insert).params(null, browser, "VIEW", avocado, now).update();
        jdbc.sql(insert).params(null, browser, "VIEW", lemonade, now).update();       // same browser: one shopper
        jdbc.sql(insert).params(user, other, "VIEW", avocado, now).update();
        jdbc.sql(insert).params(user, other, "ADD_TO_CART", avocado, now).update();
        jdbc.sql(insert).params(null, stale, "VIEW", avocado,
                java.sql.Timestamp.from(clock.instant().minus(java.time.Duration.ofDays(31)))).update(); // too old
        paid("avocado-set", "M", 1);

        JsonNode funnel = overview().get("funnel");
        assertThat(funnel.get("viewed").asInt()).isEqualTo(2);
        assertThat(funnel.get("addedToBag").asInt()).isEqualTo(1);
        assertThat(funnel.get("ordered").asInt()).isEqualTo(1);
    }
}
