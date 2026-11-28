package com.daze.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Direct-to-database helpers for tests that need orders or stock in a known state. */
public final class Fixtures {

    private Fixtures() {}

    /** Puts the catalogue back to the seed: every size has 10, every product is active, no holds. */
    public static void resetInventory(JdbcClient jdbc) {
        jdbc.sql("delete from stock_reservations").update();
        jdbc.sql("update product_variants set stock = 10").update();
        jdbc.sql("update products set status = 'ACTIVE'").update();
    }

    public static UUID variant(JdbcClient jdbc, String slug, String size) {
        return jdbc.sql("select v.id from product_variants v join products p on p.id = v.product_id where p.slug = ? and v.size = ?")
                .params(slug, size).query(UUID.class).single();
    }

    public static UUID newUser(JdbcClient jdbc) {
        String email = "fixture-" + UUID.randomUUID() + "@example.com";
        return jdbc.sql("insert into users (email, password_hash, full_name) values (?, '!', 'Fixture User') returning id")
                .param(email).query(UUID.class).single();
    }

    /** A bare PENDING_PAYMENT order (zero totals) for inventory tests. */
    public static UUID pendingOrder(JdbcClient jdbc, UUID userId) {
        return jdbc.sql("""
                        insert into orders (number, user_id, status, subtotal_paise, shipping_paise, total_paise, shipping_method,
                          packaging_name, contact_email, ship_name, ship_phone, ship_line1, ship_city, ship_state, ship_pincode,
                          idempotency_key, expires_at)
                        values (?, ?, 'PENDING_PAYMENT', 0, 0, 0, 'STANDARD', 'Test', 'fixture@example.com', 'Test', '9284830809',
                          '1 Road', 'Mumbai', 'Maharashtra', '400050', ?, ?)
                        returning id""")
                .params("TEST-" + UUID.randomUUID().toString().substring(0, 8), userId, UUID.randomUUID(),
                        Timestamp.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .query(UUID.class).single();
    }

    public static void addItem(JdbcClient jdbc, UUID orderId, String slug, String size, int qty) {
        jdbc.sql("""
                        insert into order_items (order_id, product_id, variant_id, product_name, slug, size, unit_price_paise,
                          mrp_paise, qty, line_total_paise)
                        select ?, p.id, v.id, p.name, p.slug, v.size, p.sale_price_paise, p.mrp_paise, ?, p.sale_price_paise * ?
                        from product_variants v join products p on p.id = v.product_id where p.slug = ? and v.size = ?""")
                .params(orderId, qty, qty, slug, size).update();
    }

    /** A valid new-address body (Mumbai). */
    public static java.util.Map<String, Object> addressBody() {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("name", "Riya Sharma");
        m.put("phone", "9284830809");
        m.put("line1", "12, Rose Villa, Hill Road");
        m.put("line2", "Bandra West");
        m.put("city", "Mumbai");
        m.put("state", "Maharashtra");
        m.put("pincode", "400050");
        m.put("isDefault", false);
        return m;
    }

    public static int stock(JdbcClient jdbc, String slug, String size) {
        return jdbc.sql("select v.stock from product_variants v join products p on p.id = v.product_id where p.slug = ? and v.size = ?")
                .params(slug, size).query(Integer.class).single();
    }
}
