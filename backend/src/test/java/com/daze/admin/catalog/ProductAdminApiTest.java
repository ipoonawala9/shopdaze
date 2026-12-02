package com.daze.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.support.AdminTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.TestBeans.RecordingRevalidator;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class ProductAdminApiTest extends AdminTestSupport {

    private static final String PRODUCTS = "/api/admin/products";

    @Autowired RecordingRevalidator revalidator;
    @Autowired CatalogService catalog;

    UUID actor;
    TestClient admin;
    final List<UUID> created = new ArrayList<>();

    @BeforeEach
    void signIn() throws Exception {
        clock.reset();
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
        revalidator.clear();
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : created) {
            jdbc.sql("delete from products where id = :id").param("id", id).update();
        }
        Fixtures.resetInventory(jdbc);
        catalog.evictAll();
    }

    private UUID categoryId() {
        return jdbc.sql("select id from categories where slug = 'tops'").query(UUID.class).single();
    }

    private static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private Map<String, Object> form(String name) {
        Map<String, Object> f = new HashMap<>();
        f.put("name", name);
        f.put("slug", "");
        f.put("nickname", "test top");
        f.put("description", "line one\n\nline two");
        f.put("fabricCare", "hand wash");
        f.put("sizeFit", "true to size");
        f.put("colourLabel", "Sky Blue");
        f.put("colourFamilies", List.of("blue"));
        f.put("patternTags", List.of("solid"));
        f.put("categoryId", categoryId());
        f.put("collectionIds", List.of());
        f.put("mrpPaise", 120000);
        f.put("salePricePaise", 90000);
        f.put("weightGrams", 300);
        f.put("hsnCode", "6106");
        f.put("featured", false);
        f.put("featuredRank", null);
        f.put("expectedUpdatedAt", null);
        return f;
    }

    private JsonNode create(Map<String, Object> form) throws Exception {
        String body = admin.post(PRODUCTS, form).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        created.add(UUID.fromString(node.get("id").asString()));
        return node;
    }

    private JsonNode view(String id) throws Exception {
        return json.readTree(admin.get(PRODUCTS + "/" + id).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    /** Changes the status of the product as it is now. */
    private ResultActions changeStatus(String id, String status) throws Exception {
        return admin.post(PRODUCTS + "/" + id + "/status", Map.of("status", status, "expectedUpdatedAt", view(id).get("updatedAt").asString()));
    }

    private void addImage(String id) {
        jdbc.sql("insert into product_images (product_id, url, alt, sort_order) values (:p, '/images/x.jpg', 'x', 0)")
                .param("p", UUID.fromString(id)).update();
    }

    private long audits(String action, String entityId) {
        return jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :actor and entity_id = :e")
                .param("a", action).param("actor", actor).param("e", entityId).query(Long.class).single();
    }

    @Test
    void createDraftWithFourVariants() throws Exception {
        String suffix = unique();
        JsonNode p = create(form("Mango Lassi " + suffix));
        String slug = "mango-lassi-" + suffix;
        assertThat(p.get("slug").asString()).isEqualTo(slug);
        assertThat(p.get("status").asString()).isEqualTo("DRAFT");
        assertThat(p.get("firstPublishedAt").isNull()).isTrue();
        JsonNode variants = p.get("variants");
        assertThat(variants).hasSize(4);
        String compact = slug.replace("-", "").toUpperCase();
        List<String> sizes = new ArrayList<>();
        for (JsonNode v : variants) {
            sizes.add(v.get("size").asString());
            assertThat(v.get("sku").asString()).isEqualTo("DZ-" + compact + "-" + v.get("size").asString());
            assertThat(v.get("sku").asString()).matches("^DZ-[A-Z0-9]+-(XS|S|M|L)$");
            assertThat(v.get("stock").asInt()).isZero();
            assertThat(v.get("held").asInt()).isZero();
        }
        assertThat(sizes).containsExactly("XS", "S", "M", "L");
        assertThat(p.get("description").asString()).isEqualTo("line one\n\nline two");
    }

    @Test
    void duplicateSlugIs409() throws Exception {
        String slug = "dupe-" + unique();
        Map<String, Object> f = form("Dupe One");
        f.put("slug", slug);
        create(f);
        admin.post(PRODUCTS, f).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("another product already uses this link"));
    }

    @Test
    void salePriceAboveMrpIs400() throws Exception {
        Map<String, Object> f = form("Pricey " + unique());
        f.put("salePricePaise", 130000);
        admin.post(PRODUCTS, f).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.salePricePaise").exists());
    }

    @Test
    void invalidFieldsAreAllReported() throws Exception {
        Map<String, Object> f = form("x");
        f.put("colourFamilies", List.of("Blue!", "a", "b", "c", "d", "e"));
        f.put("weightGrams", 10);
        f.put("hsnCode", "12");
        f.put("featuredRank", 100);
        f.put("categoryId", UUID.randomUUID());
        f.put("collectionIds", List.of(UUID.randomUUID()));
        f.put("mrpPaise", 50);
        admin.post(PRODUCTS, f).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.colourFamilies").exists())
                .andExpect(jsonPath("$.errors.weightGrams").exists())
                .andExpect(jsonPath("$.errors.hsnCode").exists())
                .andExpect(jsonPath("$.errors.featuredRank").exists())
                .andExpect(jsonPath("$.errors.categoryId").exists())
                .andExpect(jsonPath("$.errors.collectionIds").exists())
                .andExpect(jsonPath("$.errors.mrpPaise").exists());
    }

    @Test
    void nameWithNoLettersIs400() throws Exception {
        Map<String, Object> f = form("!!");
        admin.post(PRODUCTS, f).andExpect(status().isBadRequest());
    }

    @Test
    void publishWithoutImageIs409() throws Exception {
        JsonNode p = create(form("No Photo " + unique()));
        changeStatus(p.get("id").asString(), "ACTIVE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("add at least one photo before publishing"));
    }

    @Test
    void publishShowsOnStorefrontAtOnce() throws Exception {
        JsonNode p = create(form("Fresh Drop " + unique()));
        String id = p.get("id").asString();
        String slug = p.get("slug").asString();
        addImage(id);
        client().get("/api/products/" + slug).andExpect(status().isNotFound());
        revalidator.clear();

        changeStatus(id, "ACTIVE").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.firstPublishedAt").isNotEmpty());
        client().get("/api/products/" + slug).andExpect(status().isOk()).andExpect(jsonPath("$.name").value(p.get("name").asString()));
        assertThat(revalidator.tags()).contains("catalog");

        // an edit shows at once too, even though the detail was cached by the read above
        Map<String, Object> f = form("Fresh Drop Renamed " + unique());
        f.put("slug", slug);
        f.put("expectedUpdatedAt", view(id).get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, f).andExpect(status().isOk());
        client().get("/api/products/" + slug).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(f.get("name").toString()));
    }

    @Test
    void staleProductEditIs409() throws Exception {
        JsonNode p = create(form("Stale " + unique()));
        String id = p.get("id").asString();
        Map<String, Object> f = form("Stale First " + unique());
        f.put("slug", p.get("slug").asString());
        f.put("expectedUpdatedAt", p.get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, f).andExpect(status().isOk());
        Map<String, Object> again = form("Stale Second " + unique());
        again.put("slug", p.get("slug").asString());
        again.put("expectedUpdatedAt", p.get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, again).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this product changed since you opened it — reload to see the latest"));
        assertThat(view(id).get("name").asString()).isEqualTo(f.get("name"));
    }

    @Test
    void staleStatusChangeIs409() throws Exception {
        JsonNode p = create(form("Stale Status " + unique()));
        String id = p.get("id").asString();
        addImage(id);
        // another admin edits it: publishing what this admin was looking at must not publish that unseen edit
        Map<String, Object> f = form("Stale Status Edited " + unique());
        f.put("slug", p.get("slug").asString());
        f.put("expectedUpdatedAt", p.get("updatedAt").asString());
        String edited = json.readTree(admin.put(PRODUCTS + "/" + id, f).andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("updatedAt").asString();
        admin.post(PRODUCTS + "/" + id + "/status", Map.of("status", "ACTIVE", "expectedUpdatedAt", p.get("updatedAt").asString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this product changed since you opened it — reload to see the latest"));
        assertThat(view(id).get("status").asString()).isEqualTo("DRAFT");
        assertThat(audits(AuditService.Actions.PRODUCT_STATUS_CHANGED, id)).isZero();
        admin.post(PRODUCTS + "/" + id + "/status", Map.of("status", "ACTIVE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("reload this product and try again"));
        admin.post(PRODUCTS + "/" + id + "/status", Map.of("status", "ACTIVE", "expectedUpdatedAt", edited))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        // and the status change itself makes an older form stale
        admin.post(PRODUCTS + "/" + id + "/status", Map.of("status", "DRAFT", "expectedUpdatedAt", edited)).andExpect(status().isConflict());
    }

    @Test
    void slugLockedAfterPublish() throws Exception {
        JsonNode p = create(form("Locked " + unique()));
        String id = p.get("id").asString();
        // before publishing the link can still change
        Map<String, Object> f = form("Locked " + unique());
        String newSlug = "locked-new-" + unique();
        f.put("slug", newSlug);
        f.put("expectedUpdatedAt", p.get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, f).andExpect(status().isOk()).andExpect(jsonPath("$.slug").value(newSlug));

        addImage(id);
        changeStatus(id, "ACTIVE").andExpect(status().isOk());
        Map<String, Object> g = form("Locked " + unique());
        g.put("slug", "locked-other-" + unique());
        g.put("expectedUpdatedAt", view(id).get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, g).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("the link can't change once a product has been published"));
        // the same link is fine, and a blank link keeps it
        g.put("slug", newSlug);
        admin.put(PRODUCTS + "/" + id, g).andExpect(status().isOk());
        Map<String, Object> h = form("Locked " + unique());
        h.put("slug", "");
        h.put("expectedUpdatedAt", view(id).get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, h).andExpect(status().isOk()).andExpect(jsonPath("$.slug").value(newSlug));
    }

    @Test
    void draftAndArchivedAreAlwaysAllowed() throws Exception {
        JsonNode p = create(form("Shelved " + unique()));
        String id = p.get("id").asString();
        changeStatus(id, "ARCHIVED").andExpect(status().isOk());
        changeStatus(id, "DRAFT").andExpect(status().isOk());
        changeStatus(id, "SOLD").andExpect(status().isBadRequest());
    }

    @Test
    void stockEditAfterSaleIs409() throws Exception {
        Fixtures.resetInventory(jdbc);
        UUID variant = Fixtures.variant(jdbc, "avocado-set", "M");
        int before = jdbc.sql("select stock from product_variants where id = :id").param("id", variant).query(Integer.class).single();
        TestClient shopper = verified();
        Checkouts.pay(shopper, Checkouts.place(shopper, json, "avocado-set", "M", 2));

        admin.put("/api/admin/variants/" + variant + "/stock", Map.of("expected", before, "stock", 50))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.current").value(before - 2))
                .andExpect(jsonPath("$.detail").value("stock changed to " + (before - 2) + " since you opened this — check and try again"));

        revalidator.clear();
        admin.put("/api/admin/variants/" + variant + "/stock", Map.of("expected", before - 2, "stock", 50))
                .andExpect(status().isOk()).andExpect(jsonPath("$.stock").value(50));
        assertThat(jdbc.sql("select stock from product_variants where id = :id").param("id", variant).query(Integer.class).single()).isEqualTo(50);
        assertThat(revalidator.tags()).contains("catalog");
        admin.put("/api/admin/variants/" + variant + "/stock", Map.of("expected", 50, "stock", 10000)).andExpect(status().isBadRequest());
        admin.put("/api/admin/variants/" + variant + "/stock", Map.of("expected", 50, "stock", -1)).andExpect(status().isBadRequest());
    }

    @Test
    void archivedHiddenButOrderHistoryKeepsIt() throws Exception {
        Fixtures.resetInventory(jdbc);
        TestClient shopper = verified();
        Checkouts.Placed placed = Checkouts.place(shopper, json, "lemonade-set", "S", 1);
        Checkouts.pay(shopper, placed);
        client().get("/api/products/lemonade-set").andExpect(status().isOk());
        String id = jdbc.sql("select id from products where slug = 'lemonade-set'").query(UUID.class).single().toString();

        changeStatus(id, "ARCHIVED").andExpect(status().isOk());
        client().get("/api/products/lemonade-set").andExpect(status().isNotFound());
        shopper.get("/api/account/orders/" + placed.number()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].slug").value("lemonade-set"));
        admin.get(PRODUCTS + "?status=ARCHIVED&q=lemonade").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].slug").value("lemonade-set"));
    }

    @Test
    void everyWriteAudited() throws Exception {
        JsonNode p = create(form("Audited " + unique()));
        String id = p.get("id").asString();
        assertThat(audits(AuditService.Actions.PRODUCT_CREATED, id)).isEqualTo(1);

        Map<String, Object> f = form("Audited Again " + unique());
        f.put("slug", p.get("slug").asString());
        f.put("expectedUpdatedAt", p.get("updatedAt").asString());
        admin.put(PRODUCTS + "/" + id, f).andExpect(status().isOk());
        assertThat(audits(AuditService.Actions.PRODUCT_UPDATED, id)).isEqualTo(1);

        changeStatus(id, "ARCHIVED").andExpect(status().isOk());
        assertThat(audits(AuditService.Actions.PRODUCT_STATUS_CHANGED, id)).isEqualTo(1);

        String variant = p.get("variants").get(0).get("id").asString();
        admin.put("/api/admin/variants/" + variant + "/stock", Map.of("expected", 0, "stock", 7)).andExpect(status().isOk());
        assertThat(audits(AuditService.Actions.STOCK_CHANGED, variant)).isEqualTo(1);

        String before = jdbc.sql("select \"before\"::text from audit_log where action = 'PRODUCT_UPDATED' and entity_id = :e")
                .param("e", id).query(String.class).single();
        String after = jdbc.sql("select \"after\"::text from audit_log where action = 'PRODUCT_UPDATED' and entity_id = :e")
                .param("e", id).query(String.class).single();
        assertThat(before).contains("\"name\"").contains("Audited ");
        assertThat(after).contains("Audited Again");
    }

    @Test
    void listSearchesAndPages() throws Exception {
        String suffix = unique();
        create(form("Searchable " + suffix));
        admin.get(PRODUCTS + "?q=searchable " + suffix).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.items[0].stockTotal").value(0));
        admin.get(PRODUCTS + "?q=%25").andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        admin.get(PRODUCTS).andExpect(status().isOk()).andExpect(jsonPath("$.size").value(25));
        admin.get(PRODUCTS + "?status=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void optionsListCategoriesAndCollections() throws Exception {
        admin.get("/api/admin/catalog/options").andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[?(@.slug == 'tops')]").exists())
                .andExpect(jsonPath("$.collections[?(@.slug == 'whats-on-the-menu')]").exists());
    }

    @Test
    void customerCannotReach() throws Exception {
        signedIn().get(PRODUCTS).andExpect(status().isForbidden());
    }
}
