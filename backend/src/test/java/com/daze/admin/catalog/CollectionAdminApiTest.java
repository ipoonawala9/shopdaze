package com.daze.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.support.AdminTestSupport;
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
import tools.jackson.databind.JsonNode;

class CollectionAdminApiTest extends AdminTestSupport {

    private static final String COLLECTIONS = "/api/admin/collections";

    @Autowired RecordingRevalidator revalidator;
    @Autowired CatalogService catalog;

    UUID actor;
    TestClient admin;
    final List<UUID> collections = new ArrayList<>();
    final List<UUID> products = new ArrayList<>();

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
        products.forEach(id -> jdbc.sql("delete from products where id = :id").param("id", id).update());
        collections.forEach(id -> jdbc.sql("delete from collections where id = :id").param("id", id).update());
        catalog.evictAll();
    }

    private static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private Map<String, Object> form(String name) {
        Map<String, Object> f = new HashMap<>();
        f.put("name", name);
        f.put("slug", "");
        f.put("description", "a little drop");
        f.put("bannerUrl", null);
        f.put("sortOrder", 5);
        f.put("isNew", false); // required, like sortOrder (Jackson 3 refuses a missing primitive)
        return f;
    }

    private JsonNode create(Map<String, Object> form) throws Exception {
        JsonNode node = json.readTree(admin.post(COLLECTIONS, form).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        collections.add(UUID.fromString(node.get("id").asString()));
        return node;
    }

    @Test
    void createAndRename() throws Exception {
        String suffix = unique();
        JsonNode c = create(form("Monsoon Edit " + suffix));
        String id = c.get("id").asString();
        assertThat(c.get("slug").asString()).isEqualTo("monsoon-edit-" + suffix);
        assertThat(revalidator.tags()).contains("catalog");
        client().get("/api/collections").andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slug == 'monsoon-edit-" + suffix + "')]").exists());

        Map<String, Object> f = form("Monsoon Renamed " + suffix);
        f.put("slug", c.get("slug").asString());
        f.put("bannerUrl", "/images/monsoon.jpg");
        f.put("expectedUpdatedAt", c.get("updatedAt").asString());
        admin.put(COLLECTIONS + "/" + id, f).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Monsoon Renamed " + suffix))
                .andExpect(jsonPath("$.bannerUrl").value("/images/monsoon.jpg"));
        client().get("/api/collections").andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Monsoon Renamed " + suffix + "')]").exists());
        admin.get(COLLECTIONS).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == '" + id + "')]").exists());

        long saved = jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :u and entity_id = :e")
                .param("a", AuditService.Actions.COLLECTION_SAVED).param("u", actor).param("e", id).query(Long.class).single();
        assertThat(saved).isEqualTo(2);
    }

    @Test
    void badBannerAndDuplicateSlugAreRefused() throws Exception {
        Map<String, Object> f = form("Banner " + unique());
        f.put("bannerUrl", "https://evil.example/x.jpg");
        admin.post(COLLECTIONS, f).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.bannerUrl").exists());
        admin.post(COLLECTIONS, form("x")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());

        Map<String, Object> taken = form("Taken " + unique());
        taken.put("slug", "whats-on-the-menu");
        admin.post(COLLECTIONS, taken).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("another collection already uses this link"));
    }

    private Map<String, Object> flagged(String name, boolean isNew, Integer discount, String state, String teaser) {
        Map<String, Object> f = form(name);
        f.put("isNew", isNew);
        f.put("discountPercent", discount);
        f.put("state", state);
        f.put("teaser", teaser);
        return f;
    }

    @Test
    void flagsRoundTrip() throws Exception {
        String suffix = unique();
        JsonNode c = create(flagged("Winter Drop " + suffix, true, 20, "COMING_SOON", "dropping 20 december"));
        String id = c.get("id").asString();
        assertThat(c.get("isNew").asBoolean()).isTrue();
        assertThat(c.get("discountPercent").asInt()).isEqualTo(20);
        assertThat(c.get("state").asString()).isEqualTo("COMING_SOON");
        assertThat(c.get("teaser").asString()).isEqualTo("dropping 20 december");
        admin.get(COLLECTIONS).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].isNew").value(true))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].discountPercent").value(20))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].state").value("COMING_SOON"))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].teaser").value("dropping 20 december"));
        String slug = c.get("slug").asString();
        client().get("/api/collections/" + slug).andExpect(status().isOk())
                .andExpect(jsonPath("$.isNew").value(true))
                .andExpect(jsonPath("$.discountPercent").value(20))
                .andExpect(jsonPath("$.state").value("COMING_SOON"))
                .andExpect(jsonPath("$.teaser").value("dropping 20 december"));

        Map<String, Object> f = flagged("Winter Drop " + suffix, false, null, "LIVE", "  ");
        f.put("slug", slug);
        f.put("expectedUpdatedAt", c.get("updatedAt").asString());
        admin.put(COLLECTIONS + "/" + id, f).andExpect(status().isOk())
                .andExpect(jsonPath("$.isNew").value(false))
                .andExpect(jsonPath("$.discountPercent").doesNotExist())
                .andExpect(jsonPath("$.state").value("LIVE"))
                .andExpect(jsonPath("$.teaser").doesNotExist());

        // no state given: LIVE
        JsonNode plain = create(form("Plain " + unique()));
        assertThat(plain.get("state").asString()).isEqualTo("LIVE");
        assertThat(plain.get("isNew").asBoolean()).isFalse();
    }

    @Test
    void discountOutOfRangeIs400() throws Exception {
        for (int bad : new int[] {0, -5, 91, 100}) {
            admin.post(COLLECTIONS, flagged("Bad Discount " + unique(), false, bad, "LIVE", null))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.discountPercent").exists());
        }
        admin.post(COLLECTIONS, flagged("Bad State " + unique(), false, null, "SOLD_OUT", null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.state").exists());
        admin.post(COLLECTIONS, flagged("Long Teaser " + unique(), false, null, "LIVE", "a".repeat(121)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.teaser").exists());
        create(flagged("Edges " + unique(), false, 1, "LIVE", "a".repeat(120)));
        create(flagged("Edges " + unique(), false, 90, "LIVE", null));
    }

    private void putCherryTopIn(String collectionId) {
        jdbc.sql("insert into product_collections (product_id, collection_id) select p.id, :c from products p where p.slug = 'cherry-berry-top'")
                .param("c", UUID.fromString(collectionId)).update();
        catalog.evictAll();
    }

    @Test
    void hiddenNotListedPublicly() throws Exception {
        JsonNode c = create(flagged("Secret " + unique(), false, null, "HIDDEN", null));
        String slug = c.get("slug").asString();
        putCherryTopIn(c.get("id").asString());
        client().get("/api/collections").andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slug == '" + slug + "')]").doesNotExist())
                .andExpect(jsonPath("$[?(@.state == 'HIDDEN')]").doesNotExist());
        client().get("/api/collections/" + slug).andExpect(status().isNotFound());
        client().get("/api/products?collection=" + slug).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.items").isEmpty());
        admin.get(COLLECTIONS).andExpect(jsonPath("$[?(@.slug == '" + slug + "')]").exists());
        // the product itself is still on sale
        client().get("/api/products/cherry-berry-top").andExpect(status().isOk());
    }

    @Test
    void comingSoonListedWithNoProducts() throws Exception {
        Map<String, Object> f = flagged("Soon " + unique(), true, null, "COMING_SOON", "dropping 20 december");
        f.put("sortOrder", 0);
        JsonNode c = create(f);
        String slug = c.get("slug").asString();
        putCherryTopIn(c.get("id").asString());
        String list = client().get("/api/collections").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> slugs = new ArrayList<>();
        json.readTree(list).forEach(n -> slugs.add(n.get("slug").asString()));
        assertThat(slugs).contains(slug, "whats-on-the-menu");
        assertThat(slugs.indexOf(slug)).isLessThan(slugs.indexOf("whats-on-the-menu")); // sort order 0 before 1
        client().get("/api/collections/" + slug).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("COMING_SOON"))
                .andExpect(jsonPath("$.teaser").value("dropping 20 december"));
        client().get("/api/products?collection=" + slug).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.items").isEmpty());

        // going live shows its products
        Map<String, Object> live = flagged(c.get("name").asString(), true, null, "LIVE", null);
        live.put("slug", slug);
        live.put("expectedUpdatedAt", c.get("updatedAt").asString());
        admin.put(COLLECTIONS + "/" + c.get("id").asString(), live).andExpect(status().isOk());
        client().get("/api/products?collection=" + slug).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].slug").value("cherry-berry-top"));
    }

    @Test
    void staleEditIs409() throws Exception {
        JsonNode c = create(form("Stale " + unique()));
        String id = c.get("id").asString();
        Map<String, Object> first = flagged("Stale First " + unique(), true, 20, "LIVE", null);
        first.put("slug", c.get("slug").asString());
        first.put("expectedUpdatedAt", c.get("updatedAt").asString());
        JsonNode saved = json.readTree(admin.put(COLLECTIONS + "/" + id, first).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(java.time.Instant.parse(saved.get("updatedAt").asString())).isAfter(java.time.Instant.parse(c.get("updatedAt").asString()));

        // a second dialog opened before that save
        Map<String, Object> second = flagged("Stale Second " + unique(), false, null, "HIDDEN", null);
        second.put("slug", c.get("slug").asString());
        second.put("expectedUpdatedAt", c.get("updatedAt").asString());
        admin.put(COLLECTIONS + "/" + id, second).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this collection changed since you opened it — reload to see the latest"));
        admin.get(COLLECTIONS).andExpect(jsonPath("$[?(@.id == '" + id + "')].name").value(first.get("name")))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].discountPercent").value(20))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].updatedAt").value(saved.get("updatedAt").asString()));

        second.put("expectedUpdatedAt", null);
        admin.put(COLLECTIONS + "/" + id, second).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.expectedUpdatedAt").exists());
        second.put("expectedUpdatedAt", saved.get("updatedAt").asString());
        admin.put(COLLECTIONS + "/" + id, second).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("HIDDEN"));
    }

    @Test
    void audited() throws Exception {
        JsonNode c = create(flagged("Audited " + unique(), false, null, "LIVE", null));
        String id = c.get("id").asString();
        Map<String, Object> f = flagged(c.get("name").asString(), true, 25, "COMING_SOON", "soon");
        f.put("slug", c.get("slug").asString());
        f.put("expectedUpdatedAt", c.get("updatedAt").asString());
        revalidator.clear();
        admin.put(COLLECTIONS + "/" + id, f).andExpect(status().isOk());
        assertThat(revalidator.tags()).contains("catalog");
        var row = jdbc.sql("""
                        select before::text as b, after::text as a from audit_log
                        where action = :a and admin_user_id = :u and entity_id = :e order by id desc limit 1""")
                .param("a", AuditService.Actions.COLLECTION_SAVED).param("u", actor).param("e", id).query().singleRow();
        JsonNode before = json.readTree((String) row.get("b"));
        JsonNode after = json.readTree((String) row.get("a"));
        assertThat(before.get("isNew").asBoolean()).isFalse();
        assertThat(before.path("discountPercent").isNumber()).isFalse();
        assertThat(before.get("state").asString()).isEqualTo("LIVE");
        assertThat(after.get("isNew").asBoolean()).isTrue();
        assertThat(after.get("discountPercent").asInt()).isEqualTo(25);
        assertThat(after.get("state").asString()).isEqualTo("COMING_SOON");
        assertThat(after.get("teaser").asString()).isEqualTo("soon");
    }

    @Test
    void deleteWithProductsIs409() throws Exception {
        JsonNode c = create(form("Has Products " + unique()));
        String id = c.get("id").asString();
        UUID category = jdbc.sql("select id from categories where slug = 'tops'").query(UUID.class).single();
        Map<String, Object> p = new HashMap<>();
        p.put("name", "In Collection " + unique());
        p.put("slug", "");
        p.put("nickname", null);
        p.put("description", "");
        p.put("fabricCare", "");
        p.put("sizeFit", "");
        p.put("colourLabel", "Red");
        p.put("colourFamilies", List.of("red"));
        p.put("patternTags", List.of());
        p.put("categoryId", category);
        p.put("collectionIds", List.of(id));
        p.put("mrpPaise", 100000);
        p.put("salePricePaise", 80000);
        p.put("weightGrams", 300);
        p.put("hsnCode", null);
        p.put("featured", false);
        p.put("featuredRank", null);
        p.put("expectedUpdatedAt", null);
        JsonNode created = json.readTree(admin.post("/api/admin/products", p).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        products.add(UUID.fromString(created.get("id").asString()));

        admin.delete(COLLECTIONS + "/" + id, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("move this collection's products out first"));

        jdbc.sql("delete from product_collections where collection_id = :c").param("c", UUID.fromString(id)).update();
        revalidator.clear();
        admin.delete(COLLECTIONS + "/" + id, null).andExpect(status().isNoContent());
        assertThat(revalidator.tags()).contains("catalog");
        assertThat(jdbc.sql("select count(*) from audit_log where action = :a and entity_id = :e")
                .param("a", AuditService.Actions.COLLECTION_DELETED).param("e", id).query(Long.class).single()).isEqualTo(1);
        admin.delete(COLLECTIONS + "/" + id, null).andExpect(status().isNotFound());
    }
}
