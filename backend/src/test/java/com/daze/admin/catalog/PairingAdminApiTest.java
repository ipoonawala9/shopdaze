package com.daze.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.catalog.CatalogService;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestBeans.RecordingRevalidator;
import com.daze.support.TestClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PairingAdminApiTest extends AdminTestSupport {

    @Autowired RecordingRevalidator revalidator;
    @Autowired CatalogService catalog;

    TestClient admin;
    UUID actor;

    @BeforeEach
    void signIn() throws Exception {
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from product_pairings").update();
        catalog.evictAll();
    }

    private UUID id(String slug) {
        return jdbc.sql("select id from products where slug = ?").param(slug).query(UUID.class).single();
    }

    private String path(String slug) {
        return "/api/admin/products/" + id(slug) + "/pairings";
    }

    @Test
    void replacesInOrderAndAudits() throws Exception {
        revalidator.clear();
        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(id("pina-colada-pants"), id("avocado-set"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("pina-colada-pants"))
                .andExpect(jsonPath("$[1].slug").value("avocado-set"))
                .andExpect(jsonPath("$[0].name").isNotEmpty())
                .andExpect(jsonPath("$[0].imageUrl").isNotEmpty());
        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(id("avocado-set"), id("pina-colada-pants"))))
                .andExpect(status().isOk());
        admin.get(path("cherry-berry-top")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].slug").value("avocado-set"))
                .andExpect(jsonPath("$[1].slug").value("pina-colada-pants"));
        assertThat(jdbc.sql("select count(*) from audit_log where admin_user_id = ? and action = 'PAIRINGS_UPDATED' and entity_id = ?")
                .param(actor).param(id("cherry-berry-top").toString()).query(Long.class).single()).isEqualTo(2);
        assertThat(revalidator.tags()).contains("catalog");

        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void selfOrFiveIs400() throws Exception {
        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(id("cherry-berry-top")))).andExpect(status().isBadRequest());
        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(id("avocado-set"), id("avocado-set")))).andExpect(status().isBadRequest());
        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(id("avocado-set"), id("lemonade-set"), id("pina-colada-pants"),
                id("rosie-sip-mini-dress"), id("vanilla-latte-mini-dress")))).andExpect(status().isBadRequest());
        admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(UUID.randomUUID()))).andExpect(status().isBadRequest());
        admin.put("/api/admin/products/" + UUID.randomUUID() + "/pairings", Map.of("productIds", List.of())).andExpect(status().isNotFound());
        assertThat(jdbc.sql("select count(*) from product_pairings").query(Long.class).single()).isZero();
    }

    @Test
    void archivedProductsCannotBePaired() throws Exception {
        String slug = "archived-" + UUID.randomUUID().toString().substring(0, 8);
        UUID archived = jdbc.sql("""
                insert into products (slug, name, category_id, mrp_paise, sale_price_paise, status)
                select :slug, 'old top', category_id, 90000, 90000, 'ARCHIVED' from products where slug = 'cherry-berry-top' returning id""")
                .param("slug", slug).query(UUID.class).single();
        try {
            admin.put(path("cherry-berry-top"), Map.of("productIds", List.of(archived))).andExpect(status().isBadRequest());
        } finally {
            jdbc.sql("delete from products where id = ?").param(archived).update();
        }
    }

    @Test
    void customerCannotReach() throws Exception {
        signedIn().get(path("cherry-berry-top")).andExpect(status().isForbidden());
        client().put(path("cherry-berry-top"), Map.of("productIds", List.of())).andExpect(status().isUnauthorized());
    }
}
