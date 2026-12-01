package com.daze.admin.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestBeans.RecordingRevalidator;
import com.daze.support.TestClient;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class ContentAdminApiTest extends AdminTestSupport {

    private static final String CONTENT = "/api/admin/content";

    @Autowired RecordingRevalidator revalidator;
    @Autowired CatalogService catalog;

    UUID actor;
    TestClient admin;
    String originalTitle;
    String originalBody;

    @BeforeEach
    void signIn() throws Exception {
        clock.reset();
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
        revalidator.clear();
        originalTitle = jdbc.sql("select title from site_content where key = 'terms'").query(String.class).single();
        originalBody = jdbc.sql("select body_markdown from site_content where key = 'terms'").query(String.class).single();
    }

    @AfterEach
    void restore() {
        jdbc.sql("update site_content set title = :t, body_markdown = :b where key = 'terms'")
                .param("t", originalTitle).param("b", originalBody).update();
        catalog.evictAll();
    }

    private JsonNode read(String key) throws Exception {
        return json.readTree(admin.get(CONTENT + "/" + key).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> edit(String title, String body, String expected) {
        Map<String, Object> m = new HashMap<>();
        m.put("title", title);
        m.put("bodyMarkdown", body);
        m.put("expectedUpdatedAt", expected);
        return m;
    }

    @Test
    void editShowsOnPublicApiAtOnce() throws Exception {
        // warm the public cache first, so a stale cache would show the old text
        client().get("/api/content/terms").andExpect(status().isOk()).andExpect(jsonPath("$.title").value(originalTitle));
        admin.get(CONTENT).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.key == 'terms')].title").value(originalTitle));

        JsonNode before = read("terms");
        admin.put(CONTENT + "/terms", edit("  terms of service, updated ", "## New\u0000 terms\n\nbe kind\u0007.", before.get("updatedAt").asString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("terms of service, updated"))
                .andExpect(jsonPath("$.bodyMarkdown").value("## New terms\n\nbe kind."));

        client().get("/api/content/terms").andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("terms of service, updated"))
                .andExpect(jsonPath("$.bodyMarkdown").value("## New terms\n\nbe kind."));
        assertThat(revalidator.tags()).contains("catalog");
    }

    @Test
    void staleContentEditIs409() throws Exception {
        JsonNode before = read("terms");
        String opened = before.get("updatedAt").asString();
        admin.put(CONTENT + "/terms", edit("first edit", "one", opened)).andExpect(status().isOk());
        admin.put(CONTENT + "/terms", edit("second edit", "two", opened))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this page changed since you opened it — reload to see the latest"));
        client().get("/api/content/terms").andExpect(jsonPath("$.title").value("first edit"));
    }

    @Test
    void unknownKeyIs404() throws Exception {
        admin.get(CONTENT + "/nope").andExpect(status().isNotFound());
        admin.put(CONTENT + "/nope", edit("x", "y", "2026-01-01T00:00:00Z")).andExpect(status().isNotFound());
        assertThat(jdbc.sql("select count(*) from site_content where key = 'nope'").query(Long.class).single()).isZero();
    }

    @Test
    void validatesTitleAndBody() throws Exception {
        String opened = read("terms").get("updatedAt").asString();
        admin.put(CONTENT + "/terms", edit("  ", "body", opened)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").exists());
        admin.put(CONTENT + "/terms", edit("ok", "x".repeat(50_001), opened)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.bodyMarkdown").exists());
    }

    @Test
    void audited() throws Exception {
        String opened = read("terms").get("updatedAt").asString();
        admin.put(CONTENT + "/terms", edit("audited terms", "body", opened)).andExpect(status().isOk());
        JsonNode row = json.readTree(jdbc.sql("""
                        select jsonb_build_object('before', before, 'after', after)::text from audit_log
                        where action = :a and admin_user_id = :u and entity_id = 'terms'""")
                .param("a", AuditService.Actions.CONTENT_UPDATED).param("u", actor).query(String.class).single());
        assertThat(row.get("before").get("title").asString()).isEqualTo(originalTitle);
        assertThat(row.get("after").get("title").asString()).isEqualTo("audited terms");
    }
}
