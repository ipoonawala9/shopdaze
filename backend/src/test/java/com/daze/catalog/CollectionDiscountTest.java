package com.daze.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.support.AdminTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.TestClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * A collection discount is a real % off MRP, rounded down to whole rupees, and every price a shopper sees or pays
 * comes from it. Cherry Berry Top: MRP ₹1,199, own sale price ₹899.
 */
class CollectionDiscountTest extends AdminTestSupport {

    private static final String SLUG = "cherry-berry-top";
    private static final long MRP = 119900;
    private static final long SALE = 89900;
    /** floor(1199 × 0.70) = ₹839 (not ₹839.30). */
    private static final long THIRTY_OFF = 83900;
    /** floor(1199 × 0.60) = ₹719 (not ₹719.40). */
    private static final long FORTY_OFF = 71900;

    @Autowired CatalogService catalog;

    TestClient admin;
    final List<UUID> collections = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
        catalog.evictAll();
    }

    @AfterEach
    void cleanUp() {
        collections.forEach(id -> jdbc.sql("delete from collections where id = :id").param("id", id).update());
        Fixtures.resetInventory(jdbc);
        catalog.evictAll();
    }

    private static Map<String, Object> form(String name, Integer discount, String state) {
        Map<String, Object> f = new HashMap<>();
        f.put("name", name);
        f.put("slug", "");
        f.put("description", null);
        f.put("bannerUrl", null);
        f.put("sortOrder", 50);
        f.put("isNew", false);
        f.put("discountPercent", discount);
        f.put("state", state);
        f.put("teaser", null);
        return f;
    }

    /** Creates a collection through the admin API and puts the cherry top in it. */
    private JsonNode collectionWithCherryTop(Integer discount, String state) throws Exception {
        String name = "Sale " + UUID.randomUUID().toString().substring(0, 8);
        JsonNode c = json.readTree(admin.post("/api/admin/collections", form(name, discount, state))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        UUID id = UUID.fromString(c.get("id").asString());
        collections.add(id);
        jdbc.sql("insert into product_collections (product_id, collection_id) select p.id, :c from products p where p.slug = :slug")
                .param("c", id).param("slug", SLUG).update();
        catalog.evictAll();
        return c;
    }

    private void expectDetailPrice(long price) throws Exception {
        client().get("/api/products/" + SLUG).andExpect(status().isOk())
                .andExpect(jsonPath("$.mrp").value(MRP))
                .andExpect(jsonPath("$.salePrice").value(price));
    }

    private void expectBagPrice(long price) throws Exception {
        TestClient c = verified();
        c.put("/api/account/cart", Map.of("items", List.of(Map.of("slug", SLUG, "size", "M", "qty", 1)))).andExpect(status().isOk());
        c.get("/api/account/cart").andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].unitPrice").value(price))
                .andExpect(jsonPath("$.lines[0].mrp").value(MRP))
                .andExpect(jsonPath("$.subtotal").value(price));
    }

    @Test
    void discountAppliesEverywhere() throws Exception {
        JsonNode c = collectionWithCherryTop(30, "LIVE");
        String collectionSlug = c.get("slug").asString();

        // product card (collection page, search) and suggestions
        client().get("/api/products?collection=" + collectionSlug).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].slug").value(SLUG))
                .andExpect(jsonPath("$.items[0].mrp").value(MRP))
                .andExpect(jsonPath("$.items[0].salePrice").value((int) THIRTY_OFF))
                .andExpect(jsonPath("$.items[0].discountPercent").value(30));
        client().get("/api/products?q=cherry").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.slug == '" + SLUG + "')].salePrice").value((int) THIRTY_OFF));
        client().get("/api/search/suggest?q=cherry").andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slug == '" + SLUG + "')].salePrice").value((int) THIRTY_OFF));
        // the price filter and on-sale filter see the discounted price
        client().get("/api/products?collection=" + collectionSlug + "&maxPrice=" + THIRTY_OFF).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.facets.minPrice").value(THIRTY_OFF));

        // product detail
        expectDetailPrice(THIRTY_OFF);

        // bag and checkout quote
        TestClient shopper = verified();
        shopper.put("/api/account/cart", Map.of("items", List.of(Map.of("slug", SLUG, "size", "M", "qty", 2)))).andExpect(status().isOk());
        shopper.get("/api/account/cart").andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].unitPrice").value(THIRTY_OFF))
                .andExpect(jsonPath("$.subtotal").value(2 * THIRTY_OFF));
        shopper.post("/api/account/checkout/quote", Map.of("pincode", "400050", "shippingMethod", "STANDARD")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cart.subtotal").value(2 * THIRTY_OFF))
                .andExpect(jsonPath("$.total").value(2 * THIRTY_OFF + 9900));

        // place and pay: the order line snapshots the discounted price, MRP stays MRP
        Checkouts.Placed placed = Checkouts.place(shopper, json, SLUG, "M", 2);
        assertThat(placed.amount()).isEqualTo(2 * THIRTY_OFF + 9900);
        Checkouts.pay(shopper, placed);
        var line = jdbc.sql("""
                        select o.status, o.subtotal_paise, i.unit_price_paise, i.mrp_paise, i.line_total_paise
                        from orders o join order_items i on i.order_id = o.id where o.number = :n""")
                .param("n", placed.number()).query().singleRow();
        assertThat(line.get("status")).isEqualTo("PAID");
        assertThat(line.get("subtotal_paise")).isEqualTo(2 * THIRTY_OFF);
        assertThat(line.get("unit_price_paise")).isEqualTo(THIRTY_OFF);
        assertThat(line.get("mrp_paise")).isEqualTo(MRP);
        assertThat(line.get("line_total_paise")).isEqualTo(2 * THIRTY_OFF);
    }

    @Test
    void largestDiscountWins() throws Exception {
        collectionWithCherryTop(30, "LIVE");
        collectionWithCherryTop(40, "LIVE");
        expectDetailPrice(FORTY_OFF);
        expectBagPrice(FORTY_OFF);
        assertThat(jdbc.sql("select pp.discount_percent from product_prices pp join products p on p.id = pp.product_id where p.slug = :s")
                .param("s", SLUG).query(Integer.class).single()).isEqualTo(40);
    }

    @Test
    void discountNeverRaisesPrice() throws Exception {
        // 10% off ₹1,199 is ₹1,079, above the product's own ₹899: the ₹899 stays.
        collectionWithCherryTop(10, "LIVE");
        expectDetailPrice(SALE);
        expectBagPrice(SALE);
        client().get("/api/products?q=cherry").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.slug == '" + SLUG + "')].salePrice").value((int) SALE));
    }

    @Test
    void discountNeverGoesBelowOneRupee() throws Exception {
        // MRP ₹5 at 90% off is ₹0.50, which floors to ₹0: the price stays at ₹1.
        String slug = "tiny-" + UUID.randomUUID().toString().substring(0, 8);
        UUID product = jdbc.sql("""
                        insert into products (slug, name, category_id, mrp_paise, sale_price_paise, status)
                        values (:slug, 'Tiny Scrunchie', (select id from categories where slug = 'tops'), 500, 500, 'ACTIVE')
                        returning id""")
                .param("slug", slug).query(UUID.class).single();
        try {
            JsonNode c = json.readTree(admin.post("/api/admin/collections", form("Tiny " + slug, 90, "LIVE"))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            UUID id = UUID.fromString(c.get("id").asString());
            collections.add(id);
            jdbc.sql("insert into product_collections (product_id, collection_id) values (:p, :c)")
                    .param("p", product).param("c", id).update();
            catalog.evictAll();
            assertThat(jdbc.sql("select price_paise from product_prices where product_id = :p").param("p", product)
                    .query(Long.class).single()).isEqualTo(100L);
            client().get("/api/products/" + slug).andExpect(status().isOk())
                    .andExpect(jsonPath("$.mrp").value(500))
                    .andExpect(jsonPath("$.salePrice").value(100));
        } finally {
            jdbc.sql("delete from products where id = :id").param("id", product).update();
        }
    }

    @Test
    void comingSoonOrHiddenDiscountIgnored() throws Exception {
        collectionWithCherryTop(50, "COMING_SOON");
        collectionWithCherryTop(60, "HIDDEN");
        expectDetailPrice(SALE);
        expectBagPrice(SALE);
        var row = jdbc.sql("select pp.discount_percent, pp.price_paise from product_prices pp join products p on p.id = pp.product_id where p.slug = :s")
                .param("s", SLUG).query().singleRow();
        assertThat(row.get("discount_percent")).isNull();
        assertThat(row.get("price_paise")).isEqualTo(SALE);
    }

    @Test
    void turningDiscountOffRestoresPrice() throws Exception {
        JsonNode c = collectionWithCherryTop(30, "LIVE");
        expectDetailPrice(THIRTY_OFF); // also warms the product cache

        Map<String, Object> off = form(c.get("name").asString(), null, "LIVE");
        off.put("slug", c.get("slug").asString());
        off.put("expectedUpdatedAt", c.get("updatedAt").asString());
        admin.put("/api/admin/collections/" + c.get("id").asString(), off).andExpect(status().isOk())
                .andExpect(jsonPath("$.discountPercent").doesNotExist());
        expectDetailPrice(SALE);
        expectBagPrice(SALE);
    }

    @Test
    void deliveryCheckUsesTheDiscountedPrice() throws Exception {
        collectionWithCherryTop(30, "LIVE");
        // free standard delivery from ₹850: the ₹839 discounted price is below it, the ₹899 own price above it
        jdbc.sql("update site_settings set value = jsonb_set(value, '{freeShippingThresholdPaise}', '85000') where key = 'shipping'").update();
        try {
            catalog.evictAll();
            client().get("/api/shipping/check?pincode=400050&slug=" + SLUG).andExpect(status().isOk())
                    .andExpect(jsonPath("$.options[?(@.method == 'STANDARD')].feePaise").value(9900));
        } finally {
            jdbc.sql("update site_settings set value = jsonb_set(value, '{freeShippingThresholdPaise}', 'null') where key = 'shipping'").update();
            catalog.evictAll();
        }
    }

}
