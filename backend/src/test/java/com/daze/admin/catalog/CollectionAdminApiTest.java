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
