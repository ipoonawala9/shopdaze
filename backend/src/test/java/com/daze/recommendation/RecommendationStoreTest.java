package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.support.AdminTestSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RecommendationStoreTest extends AdminTestSupport {

    @Autowired RecommendationStore store;
    @Autowired RecommendationIndex index;

    private UUID id(String slug) {
        return jdbc.sql("select id from products where slug = ?").param(slug).query(UUID.class).single();
    }

    private List<UUID> similarTo(UUID product, String kind) {
        return jdbc.sql("select similar_product_id from product_similarity where product_id = ? and kind = ? order by score desc")
                .param(product).param(kind).query(UUID.class).list();
    }

    @Test
    void replaceSwapsAtomically() {
        UUID a = id("avocado-set"), b = id("lemonade-set"), c = id("cherry-berry-top");
        store.publish(Map.of("ALSO_BOUGHT", Map.of(a, List.of(new Scored(b, 0.9), new Scored(c, 0.2)))), Map.of());
        assertThat(similarTo(a, "ALSO_BOUGHT")).containsExactly(b, c);
        store.publish(Map.of("ALSO_BOUGHT", Map.of(a, List.of(new Scored(c, 0.5)))), Map.of("CONTENT", Map.of(a, new double[] {0.6, 0.8})));
        assertThat(similarTo(a, "ALSO_BOUGHT")).containsExactly(c);
        assertThat(jdbc.sql("select vector from product_embeddings where product_id = ? and space = 'CONTENT'").param(a)
                .query((rs, i) -> (Float[]) rs.getArray(1).getArray()).single()).containsExactly(0.6f, 0.8f);
        store.publish(Map.of("ALSO_BOUGHT", Map.of()), Map.of());
        assertThat(similarTo(a, "ALSO_BOUGHT")).isEmpty();
    }

    @Test
    void contentRebuildCoversActiveProducts() {
        index.rebuildContentNow();
        assertThat(similarTo(id("lemonade-set"), "SIMILAR").getFirst()).isEqualTo(id("avocado-set"));
        assertThat(jdbc.sql("select count(*) from product_embeddings e join products p on p.id = e.product_id where e.space = 'CONTENT' and p.status <> 'ACTIVE'")
                .query(Long.class).single()).isZero();
    }

    @Test
    void archivingAProductRebuilds() throws Exception {
        String email = uniqueAdminEmail();
        var admin = signInAdmin(email, ADMIN_PASSWORD, createAdmin(email, ADMIN_PASSWORD));
        String slug = "rec-top-" + UUID.randomUUID().toString().substring(0, 8);
        UUID created = jdbc.sql("""
                insert into products (slug, name, description, colour_families, pattern_tags, category_id, mrp_paise, sale_price_paise, status)
                select :slug, 'Cherry Twin Top', description, colour_families, pattern_tags, category_id, mrp_paise, sale_price_paise, 'ACTIVE'
                from products where slug = 'cherry-berry-top' returning id""").param("slug", slug).query(UUID.class).single();
        try {
            index.rebuildContentNow();
            assertThat(similarTo(id("cherry-berry-top"), "SIMILAR").getFirst()).isEqualTo(created);
            String updatedAt = json.readTree(admin.get("/api/admin/products/" + created).andReturn().getResponse().getContentAsString())
                    .get("updatedAt").asString();
            admin.post("/api/admin/products/" + created + "/status", Map.of("status", "ARCHIVED", "expectedUpdatedAt", updatedAt))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
            await(() -> !similarTo(id("cherry-berry-top"), "SIMILAR").contains(created));
        } finally {
            jdbc.sql("delete from products where id = ?").param(created).update();
        }
    }

    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) {
            Thread.sleep(50);
        }
        assertThat(condition.getAsBoolean()).as("condition within 5 s").isTrue();
    }
}
