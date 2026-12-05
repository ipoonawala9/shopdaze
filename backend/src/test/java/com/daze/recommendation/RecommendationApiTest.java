package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.catalog.CatalogService;
import com.daze.support.Fixtures;
import com.daze.support.TestClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class RecommendationApiTest extends ApiTestSupport {

    @Autowired RecommendationIndex index;
    @Autowired RecommendationStore store;
    @Autowired CatalogService catalog;

    final List<UUID> created = new ArrayList<>();

    @BeforeEach
    void fresh() {
        jdbc.sql("delete from product_similarity where kind in ('LEARNED', 'ALSO_BOUGHT')").update();
        jdbc.sql("delete from product_embeddings where space = 'LEARNED'").update();
        jdbc.sql("delete from product_pairings").update();
        index.rebuildContentNow();
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : created) {
            jdbc.sql("delete from products where id = ?").param(id).update();
        }
        jdbc.sql("delete from product_pairings").update();
        jdbc.sql("delete from model_runs where started_at > now() + interval '1 day'").update();
        jdbc.sql("delete from product_similarity where kind in ('LEARNED', 'ALSO_BOUGHT')").update();
        Fixtures.resetInventory(jdbc);
        index.rebuildContentNow();
    }

    private UUID id(String slug) {
        return jdbc.sql("select id from products where slug = ?").param(slug).query(UUID.class).single();
    }

    private JsonNode get(TestClient c, String path) throws Exception {
        return json.readTree(c.get(path).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static List<String> slugs(JsonNode list) {
        List<String> out = new ArrayList<>();
        list.forEach(n -> out.add(n.get("slug").asString()));
        return out;
    }

    private JsonNode recs(String slug) throws Exception {
        return get(client(), "/api/products/" + slug + "/recommendations");
    }

    @Test
    void completeTheLookPinsFirst() throws Exception {
        jdbc.sql("insert into product_pairings (product_id, paired_product_id, sort_order) values (?, ?, 0)")
                .params(id("cherry-berry-top"), id("avocado-set")).update();
        catalog.evictAll();
        JsonNode r = recs("cherry-berry-top");
        assertThat(slugs(r.get("completeTheLook"))).containsExactly("avocado-set", "pina-colada-pants");
        assertThat(r.get("completeTheLook").get(0).get("image").asString()).isNotBlank();
        assertThat(slugs(recs("avocado-set").get("completeTheLook"))).isEmpty();
    }

    @Test
    void onlyActiveOtherProducts() throws Exception {
        String slug = "twin-" + UUID.randomUUID().toString().substring(0, 8);
        UUID twin = jdbc.sql("""
                insert into products (slug, name, description, colour_families, pattern_tags, category_id, mrp_paise, sale_price_paise, status)
                select :slug, 'Cherry Twin', description, colour_families, pattern_tags, category_id, mrp_paise, sale_price_paise, 'ACTIVE'
                from products where slug = 'cherry-berry-top' returning id""").param("slug", slug).query(UUID.class).single();
        created.add(twin);
        index.rebuildContentNow();
        assertThat(slugs(recs("cherry-berry-top").get("youMayAlsoLike"))).contains(slug); // no sizes yet, so it sorts last as sold out
        jdbc.sql("update products set status = 'DRAFT' where id = ?").param(twin).update();
        catalog.evictAll();
        JsonNode r = recs("cherry-berry-top");
        assertThat(slugs(r.get("youMayAlsoLike"))).doesNotContain(slug, "cherry-berry-top").hasSizeLessThanOrEqualTo(8).isNotEmpty();
        assertThat(slugs(r.get("completeTheLook"))).doesNotContain(slug, "cherry-berry-top");
        client().get("/api/products/" + slug + "/recommendations").andExpect(status().isNotFound());
    }

    @Test
    void noDuplicatesAcrossRows() throws Exception {
        JsonNode r = recs("pina-colada-pants");
        List<String> look = slugs(r.get("completeTheLook")), more = slugs(r.get("youMayAlsoLike"));
        assertThat(look).containsExactly("cherry-berry-top");
        assertThat(more).doesNotContainAnyElementsOf(look).doesNotHaveDuplicates().doesNotContain("pina-colada-pants");
    }

    @Test
    void soldOutGoLast() throws Exception {
        assertThat(slugs(recs("rosie-sip-mini-dress").get("youMayAlsoLike")).getFirst()).isEqualTo("vanilla-latte-mini-dress");
        jdbc.sql("update product_variants set stock = 0 where product_id = ?").param(id("vanilla-latte-mini-dress")).update();
        catalog.evictAll();
        List<String> more = slugs(recs("rosie-sip-mini-dress").get("youMayAlsoLike"));
        assertThat(more.getLast()).isEqualTo("vanilla-latte-mini-dress");
    }

    @Test
    void blendFavoursCoPurchaseWhenDataGrows() throws Exception {
        // lemonade's nearest by content is avocado; customers also buy cherry with it
        store.publish(Map.of("ALSO_BOUGHT", Map.of(id("lemonade-set"), List.of(new Scored(id("cherry-berry-top"), 1.0)))), Map.of());
        assertThat(slugs(recs("lemonade-set").get("youMayAlsoLike")).getFirst()).isEqualTo("avocado-set");
        jdbc.sql("insert into model_runs (started_at, finished_at, status, baskets) values (now() + interval '2 days', now() + interval '2 days', 'KEPT', 500)").update();
        catalog.evictAll();
        assertThat(slugs(recs("lemonade-set").get("youMayAlsoLike")).getFirst()).isEqualTo("cherry-berry-top");
    }

    @Test
    void forYouUsesRecentViews() throws Exception {
        JsonNode r = get(client(), "/api/recommendations/for-you?recent=lemonade-set,no-such-piece");
        assertThat(r.get("reason").asString()).isEqualTo("picked for you");
        assertThat(slugs(r.get("items"))).startsWith("avocado-set").doesNotContain("lemonade-set").hasSizeLessThanOrEqualTo(8);
    }

    @Test
    void fallsBackToBestsellers() throws Exception {
        // other tests' paid orders raise sold counts, and CI runs tests in another order: avocado may already lead
        Integer avocadoBefore = jdbc.sql("select sold_count from products where slug = 'avocado-set'").query(Integer.class).single();
        jdbc.sql("update products set sold_count = 60 where slug = 'avocado-set'").update();
        jdbc.sql("update products set sold_count = (select max(sold_count) from products) + 50 where slug = 'pina-colada-pants'").update();
        try {
            for (String path : List.of("/api/recommendations/for-you", "/api/recommendations/for-you?recent=", "/api/recommendations/for-you?recent=nope")) {
                JsonNode r = get(client(), path);
                assertThat(r.get("reason").asString()).isEqualTo("bestsellers");
                assertThat(slugs(r.get("items"))).startsWith("pina-colada-pants").hasSize(6);
            }
        } finally {
            jdbc.sql("update products set sold_count = 0 where slug = 'pina-colada-pants'").update();
            jdbc.sql("update products set sold_count = ? where slug = 'avocado-set'").param(avocadoBefore).update();
        }
    }

    @Test
    void signedInHistoryCounts() throws Exception {
        TestClient c = signedIn().setCookie("daze_consent", "all");
        String user = json.readTree(c.get("/api/account/me").andReturn().getResponse().getContentAsString()).get("id").asString();
        jdbc.sql("insert into events (user_id, type, product_id) values (?::uuid, 'VIEW', ?)").params(user, id("lemonade-set")).update();
        JsonNode r = get(c, "/api/recommendations/for-you");
        assertThat(r.get("reason").asString()).isEqualTo("picked for you");
        assertThat(slugs(r.get("items"))).startsWith("avocado-set").doesNotContain("lemonade-set");
    }

    @Test
    void unknownSlug404() throws Exception {
        client().get("/api/products/no-such-piece/recommendations").andExpect(status().isNotFound());
    }

    @Test
    void rateLimited() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 60; i++) {
            c.get("/api/recommendations/for-you").andExpect(status().isOk());
        }
        c.get("/api/recommendations/for-you").andExpect(status().isTooManyRequests());
    }

    @Test
    void signedInHistoryNeedsConsent() throws Exception {
        // without analytics consent only what this tab sends counts, not the account's stored history
        TestClient c = signedIn();
        String user = json.readTree(c.get("/api/account/me").andReturn().getResponse().getContentAsString()).get("id").asString();
        jdbc.sql("insert into events (user_id, type, product_id) values (?::uuid, 'VIEW', ?)").params(user, id("lemonade-set")).update();
        UUID order = Fixtures.pendingOrder(jdbc, UUID.fromString(user));
        Fixtures.addItem(jdbc, order, "lemonade-set", "M", 1);
        jdbc.sql("update orders set status = 'PAID', paid_at = now() where id = ?").param(order).update();
        assertThat(get(c, "/api/recommendations/for-you").get("reason").asString()).isEqualTo("bestsellers");
        c.setCookie("daze_consent", "essential");
        assertThat(get(c, "/api/recommendations/for-you").get("reason").asString()).isEqualTo("bestsellers");
    }

    @Test
    void forYouStillShowsNewArrivalsOnceALearnedModelIsLive() throws Exception {
        List<UUID> older = jdbc.sql("select id from products where status = 'ACTIVE'").query(UUID.class).list();
        UUID drop = jdbc.sql("""
                insert into products (slug, name, description, category_id, mrp_paise, sale_price_paise, status)
                select 'lemonade-set-new-drop', 'lemonade set new drop', description, category_id, mrp_paise, sale_price_paise, 'ACTIVE'
                from products where slug = 'lemonade-set' returning id""").query(UUID.class).single();
        created.add(drop);
        index.rebuildContentNow();
        Map<UUID, double[]> learned = new java.util.HashMap<>();
        for (UUID p : older) {
            learned.put(p, p.equals(id("lemonade-set")) ? new double[] {1, 0} : new double[] {0.2, 1});
        }
        store.publish(Map.of("LEARNED", Map.of(id("lemonade-set"), List.of(new Scored(id("avocado-set"), 0.5)))), Map.of("LEARNED", learned));
        jdbc.sql("insert into model_runs (started_at, finished_at, status, eligible_actors) values (now() + interval '2 days', now() + interval '2 days', 'PUBLISHED', 1000)").update();

        JsonNode r = get(client(), "/api/recommendations/for-you?recent=lemonade-set");
        assertThat(r.get("reason").asString()).isEqualTo("picked for you");
        assertThat(slugs(r.get("items"))).contains("lemonade-set-new-drop").doesNotContain("lemonade-set");
    }
}
