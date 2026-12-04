package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.TestClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class EventApiTest extends ApiTestSupport {

    @Autowired com.daze.support.TestBeans.MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private TestClient consenting() {
        return client().setCookie("daze_consent", "all");
    }

    private long count(String where, Object param) {
        return jdbc.sql("select count(*) from events where " + where).param(param).query(Long.class).single();
    }

    private static Map<String, String> view(String slug) {
        return Map.of("type", "VIEW", "slug", slug);
    }

    @Test
    void noConsentStoresNothing() throws Exception {
        TestClient c = client();
        long before = jdbc.sql("select count(*) from events").query(Long.class).single();
        var res = c.post("/api/events", view("avocado-set")).andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(res.getCookie("daze_aid")).isNull();
        c.setCookie("daze_consent", "essential");
        c.post("/api/events", view("lemonade-set")).andExpect(status().isNoContent());
        assertThat(c.cookie("daze_aid")).isNull();
        assertThat(jdbc.sql("select count(*) from events").query(Long.class).single()).isEqualTo(before);
    }

    @Test
    void consentStoresAndSetsAnonCookie() throws Exception {
        TestClient c = consenting();
        var res = c.post("/api/events", view("avocado-set")).andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(res.getHeaders("Set-Cookie")).anySatisfy(h -> assertThat(h)
                .startsWith("daze_aid=").contains("HttpOnly").contains("SameSite=Lax").contains("Max-Age=31536000"));
        String aid = c.cookie("daze_aid");
        assertThat(count("anon_id = ?::uuid and type = 'VIEW'", aid)).isEqualTo(1);
        c.post("/api/events", Map.of("type", "ADD_TO_CART", "slug", "avocado-set")).andExpect(status().isNoContent());
        assertThat(c.cookie("daze_aid")).isEqualTo(aid);
        assertThat(count("anon_id = ?::uuid", aid)).isEqualTo(2);
    }

    @Test
    void signedInEventCarriesUser() throws Exception {
        TestClient c = signedIn().setCookie("daze_consent", "all");
        String id = json.readTree(c.get("/api/account/me").andReturn().getResponse().getContentAsString()).get("id").asString();
        c.post("/api/events", view("cherry-berry-top")).andExpect(status().isNoContent());
        assertThat(count("user_id = ?::uuid and anon_id is not null", id)).isEqualTo(1);
    }

    @Test
    void repeatWithin30MinutesIsIgnored() throws Exception {
        TestClient c = consenting();
        c.post("/api/events", view("pina-colada-pants")).andExpect(status().isNoContent());
        c.post("/api/events", view("pina-colada-pants")).andExpect(status().isNoContent());
        assertThat(count("anon_id = ?::uuid", c.cookie("daze_aid"))).isEqualTo(1);
    }

    @Test
    void unknownProductIgnored() throws Exception {
        TestClient c = consenting();
        c.post("/api/events", view("no-such-dress")).andExpect(status().isNoContent());
        String aid = c.cookie("daze_aid");
        assertThat(aid == null ? 0 : count("anon_id = ?::uuid", aid)).isZero();
    }

    @Test
    void draftProductIgnored() throws Exception {
        String slug = "draft-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.sql("""
                insert into products (slug, name, category_id, mrp_paise, sale_price_paise, status)
                select :slug, 'draft piece', category_id, 150000, 150000, 'DRAFT' from products where slug = 'avocado-set'""")
                .param("slug", slug).update();
        try {
            TestClient c = consenting();
            c.post("/api/events", view(slug)).andExpect(status().isNoContent());
            assertThat(count("product_id = (select id from products where slug = ?)", slug)).isZero();
        } finally {
            jdbc.sql("delete from products where slug = ?").param(slug).update(); // other tests count the catalogue
        }
    }

    @Test
    void badTypeIs400() throws Exception {
        TestClient c = consenting();
        c.post("/api/events", Map.of("type", "PURCHASE", "slug", "avocado-set")).andExpect(status().isBadRequest());
        c.post("/api/events", Map.of("type", "VIEW", "slug", "Avocado Set!")).andExpect(status().isBadRequest());
        c.post("/api/events", Map.of("type", "VIEW", "slug", "x".repeat(200))).andExpect(status().isBadRequest());
    }

    @Test
    void rateLimited() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 60; i++) {
            c.post("/api/events", view("avocado-set")).andExpect(status().isNoContent());
        }
        c.post("/api/events", view("avocado-set")).andExpect(status().isTooManyRequests());
    }

    @Test
    void forgetDeletesThisBrowsersEvents() throws Exception {
        TestClient c = consenting();
        c.post("/api/events", view("lemonade-set")).andExpect(status().isNoContent());
        String aid = c.cookie("daze_aid");
        TestClient other = consenting();
        other.post("/api/events", view("lemonade-set")).andExpect(status().isNoContent());

        c.post("/api/events/forget", null).andExpect(status().isNoContent())
                .andExpect(header().stringValues("Set-Cookie", org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.containsString("Max-Age=0"))));
        assertThat(count("anon_id = ?::uuid", aid)).isZero();
        assertThat(c.cookie("daze_aid")).isNull();
        assertThat(count("anon_id = ?::uuid", other.cookie("daze_aid"))).isEqualTo(1);
    }

    @Test
    void deletingAccountDeletesEvents() throws Exception {
        TestClient c = signedIn().setCookie("daze_consent", "all");
        String id = json.readTree(c.get("/api/account/me").andReturn().getResponse().getContentAsString()).get("id").asString();
        c.post("/api/events", view("rosie-sip-mini-dress")).andExpect(status().isNoContent());
        assertThat(count("user_id = ?::uuid", id)).isEqualTo(1);
        c.delete("/api/account", Map.of("password", "summer-in-goa-2026")).andExpect(status().isNoContent());
        assertThat(count("user_id = ?::uuid", id)).isZero();
    }

    @Test
    void dailyCapPerAddress() throws Exception {
        // one request a second never trips the per-minute limit, but one address can't store more than 500 a day
        TestClient c = consenting();
        int first429 = -1;
        for (int i = 0; i < 520 && first429 < 0; i++) {
            clock.advance(Duration.ofSeconds(1));
            var res = c.post("/api/events", view(i % 2 == 0 ? "avocado-set" : "lemonade-set")).andReturn().getResponse();
            if (res.getStatus() == 429) {
                first429 = i;
            }
        }
        assertThat(first429).isBetween(500, 510); // the minute bucket refills one a second, so this is the daily one
    }

    @Test
    void forgetAlsoForgetsTheSignedInShopper() throws Exception {
        TestClient c = signedIn().setCookie("daze_consent", "all");
        String id = json.readTree(c.get("/api/account/me").andReturn().getResponse().getContentAsString()).get("id").asString();
        c.post("/api/events", view("rosie-sip-mini-dress")).andExpect(status().isNoContent());
        // the same account browsing on another device, under another anonymous id
        jdbc.sql("insert into events (user_id, anon_id, type, product_id) select ?::uuid, ?, 'VIEW', id from products where slug = 'lemonade-set'")
                .params(id, UUID.randomUUID()).update();
        c.setCookie("daze_aid", ""); // cookies cleared since
        c.post("/api/events/forget", null).andExpect(status().isNoContent());
        assertThat(count("user_id = ?::uuid", id)).isZero();
    }
}
