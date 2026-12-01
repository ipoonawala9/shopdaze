package com.daze.admin.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.media.CloudinarySigner;
import com.daze.settings.SettingsService;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestBeans.RecordingRevalidator;
import com.daze.support.TestClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class HomeSettingsApiTest extends AdminTestSupport {

    private static final String HOME = "/api/admin/home";
    static final String HERO_ALT =
            "Three friends in a garden wearing the Vanilla Latte Mini Dress, the Avocado Set and the Cherry Berry Top";

    @Autowired RecordingRevalidator revalidator;
    @Autowired SettingsService settings;
    @Autowired CatalogService catalog;
    @Autowired CloudinarySigner signer;

    UUID actor;
    TestClient admin;
    String originalHome;
    String originalCategory;

    @BeforeEach
    void signIn() throws Exception {
        clock.reset();
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
        revalidator.clear();
        originalHome = jdbc.sql("select value::text from site_settings where key = 'home'").query(String.class).single();
        originalCategory = jdbc.sql("select row_to_json(c)::text from categories c where slug = 'tops'").query(String.class).single();
    }

    @AfterEach
    void restore() {
        jdbc.sql("update site_settings set value = cast(:v as jsonb) where key = 'home'").param("v", originalHome).update();
        jdbc.sql("""
                        update categories c set name = o.name, image_url = o.image_url, sort_order = o.sort_order
                        from json_populate_record(null::categories, cast(:o as json)) o where c.slug = 'tops'""")
                .param("o", originalCategory).update();
        settings.evict();
        catalog.evictAll();
    }

    private static Map<String, Object> cta(String label, String href) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("href", href);
        return m;
    }

    private static Map<String, Object> slide(String mediaUrl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mediaKind", "IMAGE");
        m.put("mediaUrl", mediaUrl);
        m.put("mobileMediaUrl", null);
        m.put("posterUrl", null);
        m.put("alt", "a sunny garden");
        m.put("eyebrow", null);
        m.put("headline", null);
        m.put("headlineAccent", null);
        m.put("primaryCta", cta("shop now", "/shop"));
        m.put("secondaryCta", null);
        return m;
    }

    private static Map<String, Object> home(boolean announce, List<Map<String, Object>> slides) {
        Map<String, Object> m = new HashMap<>();
        m.put("announcement", Map.of("enabled", announce, "text", "free shipping this weekend"));
        m.put("heroSlides", slides);
        return m;
    }

    private static List<Map<String, Object>> slides(int n) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(slide("/lifestyle/hero-" + (i + 1) + ".webp"));
        }
        return list;
    }

    @Test
    void seededHomeMatchesStorefront() throws Exception {
        admin.get(HOME).andExpect(status().isOk())
                .andExpect(jsonPath("$.announcement.enabled").value(true))
                .andExpect(jsonPath("$.announcement.text").value("25% off collection 1 · every order packed with your name on it"))
                .andExpect(jsonPath("$.heroSlides.length()").value(1))
                .andExpect(jsonPath("$.heroSlides[0].mediaKind").value("IMAGE"))
                .andExpect(jsonPath("$.heroSlides[0].mediaUrl").value("/lifestyle/hero-1.webp"))
                .andExpect(jsonPath("$.heroSlides[0].alt").value(HERO_ALT))
                .andExpect(jsonPath("$.heroSlides[0].headline").doesNotExist())
                .andExpect(jsonPath("$.heroSlides[0].primaryCta.label").value("shop now"))
                .andExpect(jsonPath("$.heroSlides[0].primaryCta.href").value("/shop"));
        client().get("/api/site").andExpect(status().isOk())
                .andExpect(jsonPath("$.announcement.text").value("25% off collection 1 · every order packed with your name on it"))
                .andExpect(jsonPath("$.heroSlides[0].mediaUrl").value("/lifestyle/hero-1.webp"))
                .andExpect(jsonPath("$.footer.legalName").value("Dazé"))
                .andExpect(jsonPath("$.footer.registrationLine").doesNotExist());
    }

    @Test
    void savedHomeShowsOnPublicSiteAtOnceAndIsAudited() throws Exception {
        client().get("/api/site").andExpect(status().isOk()); // warm the cache
        Map<String, Object> video = slide("https://res.cloudinary.com/daze-test/video/upload/q_auto/v1/daze/site/summer.mp4");
        video.put("mediaKind", "VIDEO");
        video.put("posterUrl", "https://res.cloudinary.com/daze-test/video/upload/so_0,f_jpg,q_auto/v1/daze/site/summer.jpg");
        video.put("headline", "  summer, but make it ");
        video.put("headlineAccent", "dazé");
        video.put("secondaryCta", cta("see the menu", "/collections/whats-on-the-menu?sort=new#top"));
        Map<String, Object> photo = slide("https://res.cloudinary.com/daze-test/image/upload/f_auto,q_auto/v1/daze/site/a.jpg");
        photo.put("mobileMediaUrl", "/lifestyle/hero-1.webp");
        admin.put(HOME, home(true, List.of(video, photo))).andExpect(status().isOk())
                .andExpect(jsonPath("$.heroSlides[0].headline").value("summer, but make it"));
        client().get("/api/site").andExpect(status().isOk())
                .andExpect(jsonPath("$.announcement.text").value("free shipping this weekend"))
                .andExpect(jsonPath("$.heroSlides.length()").value(2))
                .andExpect(jsonPath("$.heroSlides[0].mediaKind").value("VIDEO"))
                .andExpect(jsonPath("$.heroSlides[0].secondaryCta.href").value("/collections/whats-on-the-menu?sort=new#top"))
                .andExpect(jsonPath("$.heroSlides[1].mobileMediaUrl").value("/lifestyle/hero-1.webp"));
        assertThat(revalidator.tags()).contains("catalog");
        long rows = jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :u")
                .param("a", AuditService.Actions.HOME_UPDATED).param("u", actor).query(Long.class).single();
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void unsafeHeroLinksAre400() throws Exception {
        for (String href : new String[] {"javascript:alert(1)", "//evil.example", "/\\evil", "https://evil.example", "/shop\nx", ""}) {
            Map<String, Object> s = slide("/lifestyle/hero-1.webp");
            s.put("primaryCta", cta("shop now", href));
            admin.put(HOME, home(true, List.of(s))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors['heroSlides[0].primaryCta.href']").exists());
            Map<String, Object> second = slide("/lifestyle/hero-1.webp");
            second.put("secondaryCta", cta("see more", href));
            admin.put(HOME, home(true, List.of(second))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors['heroSlides[0].secondaryCta.href']").exists());
        }
        client().get("/api/site").andExpect(jsonPath("$.heroSlides[0].primaryCta.href").value("/shop"));
    }

    @Test
    void foreignImageHostIs400() throws Exception {
        for (String url : new String[] {"https://evil.example/a.jpg", "https://res.cloudinary.com/someone-else/image/upload/a.jpg",
                "//evil.example/a.jpg", "javascript:alert(1)", "/../etc/passwd", "data:image/png;base64,AAAA"}) {
            admin.put(HOME, home(true, List.of(slide(url)))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors['heroSlides[0].mediaUrl']").exists());
            Map<String, Object> s = slide("/lifestyle/hero-1.webp");
            s.put("mobileMediaUrl", url);
            admin.put(HOME, home(true, List.of(s))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors['heroSlides[0].mobileMediaUrl']").exists());
        }
    }

    @Test
    void fourSlidesIsFine() throws Exception {
        admin.put(HOME, home(true, slides(4))).andExpect(status().isOk());
        admin.put(HOME, home(true, slides(6))).andExpect(status().isOk());
    }

    @Test
    void sevenSlidesIs400() throws Exception {
        admin.put(HOME, home(true, slides(7))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.heroSlides").exists());
        admin.put(HOME, home(true, slides(0))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.heroSlides").exists());
    }

    @Test
    void videoNeedsPoster() throws Exception {
        Map<String, Object> video = slide("https://res.cloudinary.com/daze-test/video/upload/q_auto/v1/daze/site/summer.mp4");
        video.put("mediaKind", "VIDEO");
        admin.put(HOME, home(true, List.of(video))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['heroSlides[0].posterUrl']").exists());
        Map<String, Object> odd = slide("/lifestyle/hero-1.webp");
        odd.put("mediaKind", "GIF");
        admin.put(HOME, home(true, List.of(odd))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['heroSlides[0].mediaKind']").exists());
    }

    @Test
    void slideTextLimits() throws Exception {
        Map<String, Object> s = slide("/lifestyle/hero-1.webp");
        s.put("alt", " ");
        s.put("headline", "x".repeat(61));
        s.put("eyebrow", "x".repeat(61));
        s.put("headlineAccent", "x".repeat(21));
        s.put("primaryCta", cta("x".repeat(25), "/shop"));
        Map<String, Object> body = home(true, List.of(s));
        body.put("announcement", Map.of("enabled", true, "text", "x".repeat(121)));
        admin.put(HOME, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['heroSlides[0].alt']").exists())
                .andExpect(jsonPath("$.errors['heroSlides[0].headline']").exists())
                .andExpect(jsonPath("$.errors['heroSlides[0].eyebrow']").exists())
                .andExpect(jsonPath("$.errors['heroSlides[0].headlineAccent']").exists())
                .andExpect(jsonPath("$.errors['heroSlides[0].primaryCta.label']").exists())
                .andExpect(jsonPath("$.errors['announcement.text']").exists());
    }

    @Test
    void publicSiteHidesDisabledAnnouncement() throws Exception {
        admin.put(HOME, home(false, slides(1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.announcement.enabled").value(false));
        client().get("/api/site").andExpect(status().isOk())
                .andExpect(jsonPath("$.announcement").doesNotExist())
                .andExpect(jsonPath("$.heroSlides.length()").value(1));
    }

    @Test
    void siteUploadTicketAndVerify() throws Exception {
        admin.post("/api/admin/uploads/site-image", Map.of("kind", "VIDEO")).andExpect(status().isOk())
                .andExpect(jsonPath("$.folder").value("daze/site")).andExpect(jsonPath("$.kind").value("VIDEO"));
        admin.post("/api/admin/uploads/site-image", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.folder").value("daze/site")).andExpect(jsonPath("$.kind").value("IMAGE"));

        Map<String, Object> img = new HashMap<>();
        img.put("publicId", "daze/site/banner-1");
        img.put("version", 7);
        img.put("format", "jpg");
        img.put("signature", signer.sign(Map.of("public_id", "daze/site/banner-1", "version", "7")));
        admin.post("/api/admin/uploads/verify", Map.of("image", img, "folder", "site")).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://res.cloudinary.com/daze-test/image/upload/f_auto,q_auto/v7/daze/site/banner-1.jpg"));
        admin.post("/api/admin/uploads/verify", Map.of("image", img, "folder", "products")).andExpect(status().isBadRequest());
        Map<String, Object> product = new HashMap<>(img);
        product.put("publicId", "daze/products/banner-1");
        product.put("signature", signer.sign(Map.of("public_id", "daze/products/banner-1", "version", "7")));
        admin.post("/api/admin/uploads/verify", Map.of("image", product, "folder", "site")).andExpect(status().isBadRequest());
    }

    @Test
    void categoryEditShowsOnPublicApi() throws Exception {
        String id = jdbc.sql("select id::text from categories where slug = 'tops'").query(String.class).single();
        client().get("/api/categories").andExpect(status().isOk()); // warm the cache
        admin.put("/api/admin/categories/" + id, Map.of("name", "  tops & tees ", "imageUrl", "/lifestyle/hero-1.webp", "sortOrder", 3))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("tops & tees"));
        client().get("/api/categories").andExpect(jsonPath("$[?(@.slug == 'tops')].name").value("tops & tees"))
                .andExpect(jsonPath("$[?(@.slug == 'tops')].imageUrl").value("/lifestyle/hero-1.webp"));
        admin.get("/api/admin/categories").andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == '" + id + "')].sortOrder").value(3));
        assertThat(revalidator.tags()).contains("catalog");
        long rows = jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :u and entity_id = :e")
                .param("a", AuditService.Actions.CATEGORY_UPDATED).param("u", actor).param("e", id).query(Long.class).single();
        assertThat(rows).isEqualTo(1);

        admin.put("/api/admin/categories/" + id, Map.of("name", "x".repeat(41), "imageUrl", "https://evil.example/a.jpg", "sortOrder", 3))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists()).andExpect(jsonPath("$.errors.imageUrl").exists());
        admin.put("/api/admin/categories/" + UUID.randomUUID(), Map.of("name", "ghost", "sortOrder", 1)).andExpect(status().isNotFound());
    }
}
