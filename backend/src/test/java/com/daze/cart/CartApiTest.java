package com.daze.cart;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.Fixtures;
import com.daze.support.TestClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CartApiTest extends ApiTestSupport {

    @BeforeEach
    @AfterEach
    void reset() {
        Fixtures.resetInventory(jdbc);
    }

    private static Map<String, Object> line(String slug, String size, int qty) {
        Map<String, Object> m = new HashMap<>();
        m.put("slug", slug);
        m.put("size", size);
        m.put("qty", qty);
        return m;
    }

    private static Map<String, Object> bag(Object... lines) {
        return Map.of("items", List.of(lines));
    }

    @Test
    void replaceThenGetRoundTrips() throws Exception {
        TestClient c = signedIn();
        c.put("/api/account/cart", bag(line("avocado-set", "M", 2), line("cherry-berry-top", "S", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(344700))
                .andExpect(jsonPath("$.count").value(3))
                .andExpect(jsonPath("$.checkoutReady").value(true));
        c.get("/api/account/cart")
                .andExpect(jsonPath("$.lines[*].slug").value(contains("avocado-set", "cherry-berry-top")))
                .andExpect(jsonPath("$.lines[0].name").value("Avocado Set"))
                .andExpect(jsonPath("$.lines[0].image").value("/products/avocado-set/1.webp"))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(127400))
                .andExpect(jsonPath("$.lines[0].mrp").value(169900));
    }

    @Test
    void replaceIgnoresClientPricesAndClampsQuantities() throws Exception {
        TestClient c = signedIn();
        Map<String, Object> tampered = line("avocado-set", "M", 50);
        tampered.put("salePrice", 1);
        tampered.put("unitPrice", 1);
        tampered.put("mrp", 1);
        c.put("/api/account/cart", bag(tampered, line("nope", "M", 1), line("avocado-set", "XXL", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].qty").value(5))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(127400))
                .andExpect(jsonPath("$.subtotal").value(637000));
    }

    @Test
    void duplicateLinesAreSummed() throws Exception {
        signedIn().put("/api/account/cart", bag(line("lemonade-set", "S", 2), line("lemonade-set", "S", 2)))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].qty").value(4));
    }

    @Test
    void archivedProductFlagged() throws Exception {
        TestClient c = signedIn();
        c.put("/api/account/cart", bag(line("lemonade-set", "M", 1))).andExpect(jsonPath("$.checkoutReady").value(true));
        jdbc.sql("update products set status = 'ARCHIVED' where slug = 'lemonade-set'").update();
        c.get("/api/account/cart")
                .andExpect(jsonPath("$.lines[0].problem").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.checkoutReady").value(false));
    }

    @Test
    void lowStockFlagged() throws Exception {
        jdbc.sql("update product_variants set stock = 1 where id = ?").param(Fixtures.variant(jdbc, "pina-colada-pants", "M")).update();
        signedIn().put("/api/account/cart", bag(line("pina-colada-pants", "M", 3)))
                .andExpect(jsonPath("$.lines[0].problem").value("ONLY_N_LEFT"))
                .andExpect(jsonPath("$.lines[0].available").value(1))
                .andExpect(jsonPath("$.checkoutReady").value(false));
    }

    @Test
    void soldOutFlagged() throws Exception {
        jdbc.sql("update product_variants set stock = 0 where id = ?").param(Fixtures.variant(jdbc, "pina-colada-pants", "L")).update();
        signedIn().put("/api/account/cart", bag(line("pina-colada-pants", "L", 1)))
                .andExpect(jsonPath("$.lines[0].problem").value("SOLD_OUT"));
    }

    @Test
    void draftProductsCannotBeAddedOrSeen() throws Exception {
        jdbc.sql("update products set status = 'DRAFT' where slug = 'rosie-sip-mini-dress'").update();
        signedIn().put("/api/account/cart", bag(line("rosie-sip-mini-dress", "M", 1), line("avocado-set", "M", 1)))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].slug").value("avocado-set"));
    }

    @Test
    void hugeQuantitiesAreCappedNotOverflowed() throws Exception {
        signedIn().put("/api/account/cart", bag(line("avocado-set", "M", Integer.MAX_VALUE), line("avocado-set", "M", Integer.MAX_VALUE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].qty").value(5));
    }

    @Test
    void tooManyLines400() throws Exception {
        List<Object> lines = new ArrayList<>();
        String[] slugs = {"avocado-set", "cherry-berry-top", "vanilla-latte-mini-dress", "lemonade-set", "pina-colada-pants", "rosie-sip-mini-dress"};
        for (String slug : slugs) for (String size : new String[] {"XS", "S", "M", "L"}) if (lines.size() < 21) lines.add(line(slug, size, 1));
        signedIn().put("/api/account/cart", Map.of("items", lines)).andExpect(status().isBadRequest());
    }

    @Test
    void emptyAndClear() throws Exception {
        TestClient c = signedIn();
        c.get("/api/account/cart").andExpect(jsonPath("$.lines.length()").value(0)).andExpect(jsonPath("$.checkoutReady").value(false));
        c.put("/api/account/cart", bag(line("avocado-set", "S", 1))).andExpect(status().isOk());
        c.delete("/api/account/cart", null).andExpect(status().isNoContent());
        c.get("/api/account/cart").andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void cartIsPrivate() throws Exception {
        TestClient a = signedIn();
        a.put("/api/account/cart", bag(line("avocado-set", "M", 2))).andExpect(status().isOk());
        signedIn().get("/api/account/cart").andExpect(jsonPath("$.lines.length()").value(0));
        client().get("/api/account/cart").andExpect(status().isUnauthorized());
    }
}
