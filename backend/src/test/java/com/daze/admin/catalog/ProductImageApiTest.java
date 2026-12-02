package com.daze.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.media.CloudinaryProperties;
import com.daze.media.CloudinarySigner;
import com.daze.support.AdminTestSupport;
import com.daze.support.Fixtures;
import com.daze.support.TestBeans.FakeCloudinaryClient;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class ProductImageApiTest extends AdminTestSupport {

    @Autowired RecordingRevalidator revalidator;
    @Autowired FakeCloudinaryClient cloudinary;
    @Autowired CloudinarySigner signer;
    @Autowired CatalogService catalog;
    @MockitoSpyBean CloudinaryProperties props;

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
        cloudinary.clear();
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : created) {
            jdbc.sql("delete from products where id = :id").param("id", id).update();
        }
        Fixtures.resetInventory(jdbc);
        catalog.evictAll();
    }

    private String newProduct(String status) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UUID id = jdbc.sql("""
                        insert into products (slug, name, description, fabric_care, size_fit, colour_label, category_id, mrp_paise,
                          sale_price_paise, status, weight_grams)
                        values (:slug, :name, 'd', 'c', 'f', 'Blue', (select id from categories where slug = 'tops'), 120000, 90000,
                          :status, 300) returning id""")
                .param("slug", "img-" + suffix).param("name", "Image Test " + suffix).param("status", status)
                .query(UUID.class).single();
        created.add(id);
        return id.toString();
    }

    private Map<String, Object> upload(String publicId, long version, String format) {
        Map<String, Object> m = new HashMap<>();
        m.put("publicId", publicId);
        m.put("version", version);
        m.put("format", format);
        m.put("signature", signer.sign(Map.of("public_id", publicId, "version", Long.toString(version))));
        return m;
    }

    private Map<String, Object> add(Map<String, Object> image, String alt) {
        Map<String, Object> m = new HashMap<>();
        m.put("image", image);
        m.put("alt", alt);
        return m;
    }

    private JsonNode addOk(String productId, String publicId, String alt) throws Exception {
        String body = admin.post("/api/admin/products/" + productId + "/images", add(upload(publicId, 7, "jpg"), alt))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private ResultActions publish(String id) throws Exception {
        String updatedAt = json.readTree(admin.get("/api/admin/products/" + id).andReturn().getResponse().getContentAsString()).get("updatedAt").asString();
        return admin.post("/api/admin/products/" + id + "/status", Map.of("status", "ACTIVE", "expectedUpdatedAt", updatedAt));
    }

    private long audits(String action, String productId) {
        return jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :actor and entity_id = :e")
                .param("a", action).param("actor", actor).param("e", productId).query(Long.class).single();
    }

    private long imageCount(String productId) {
        return jdbc.sql("select count(*) from product_images where product_id = :p").param("p", UUID.fromString(productId)).query(Long.class).single();
    }

    @Test
    void addReorderAltDelete() throws Exception {
        String id = newProduct("DRAFT");
        String base = "/api/admin/products/" + id + "/images";

        JsonNode one = addOk(id, "daze/products/a1", "front view");
        assertThat(one).hasSize(1);
        assertThat(one.get(0).get("url").asString()).isEqualTo("https://res.cloudinary.com/daze-test/image/upload/f_auto,q_auto/v7/daze/products/a1.jpg");
        assertThat(one.get(0).get("alt").asString()).isEqualTo("front view");
        JsonNode two = addOk(id, "daze/products/a2", "back view");
        assertThat(two).hasSize(2);
        String first = two.get(0).get("id").asString();
        String second = two.get(1).get("id").asString();
        assertThat(audits(AuditService.Actions.IMAGE_ADDED, id)).isEqualTo(2);
        assertThat(revalidator.tags()).contains("catalog");

        admin.put(base + "/order", Map.of("imageIds", List.of(second, first))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(second)).andExpect(jsonPath("$[1].id").value(first));
        assertThat(audits(AuditService.Actions.IMAGES_REORDERED, id)).isEqualTo(1);

        admin.patch(base + "/" + first, Map.of("alt", "new alt")).andExpect(status().isOk())
                .andExpect(jsonPath("$[1].alt").value("new alt"));
        admin.patch(base + "/" + first, Map.of("alt", "  ")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.alt").exists());
        assertThat(audits(AuditService.Actions.IMAGE_UPDATED, id)).isEqualTo(1);

        revalidator.clear();
        admin.delete(base + "/" + second, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        assertThat(audits(AuditService.Actions.IMAGE_REMOVED, id)).isEqualTo(1);
        assertThat(cloudinary.destroyed()).containsExactly("daze/products/a2");
        assertThat(revalidator.tags()).contains("catalog");
    }

    private String removeOnlyImage(String productId) throws Exception {
        String imageId = jdbc.sql("select id from product_images where product_id = :p").param("p", UUID.fromString(productId)).query(UUID.class).single().toString();
        admin.delete("/api/admin/products/" + productId + "/images/" + imageId, null).andExpect(status().isOk());
        return imageId;
    }

    private void orderWithImage(String productId, String imageUrl) {
        UUID order = Fixtures.pendingOrder(jdbc, Fixtures.newUser(jdbc));
        Fixtures.addItem(jdbc, order, "avocado-set", "M", 1);
        jdbc.sql("update order_items set image_url = :u where order_id = :o").param("u", imageUrl).param("o", order).update();
    }

    /** Past orders show the photo they were bought with: it stays in Cloudinary after it's taken off the product. */
    @Test
    void photoInAPastOrderIsNotDestroyed() throws Exception {
        String id = newProduct("DRAFT");
        String publicId = "daze/products/ord" + UUID.randomUUID().toString().substring(0, 8);
        String url = addOk(id, publicId, "front").get(0).get("url").asString();
        orderWithImage(id, url);
        removeOnlyImage(id);
        assertThat(imageCount(id)).isZero();
        assertThat(cloudinary.destroyed()).isEmpty();

        // the same asset under another delivery URL (another version of it)
        String other = "daze/products/ord" + UUID.randomUUID().toString().substring(0, 8);
        addOk(id, other, "front");
        orderWithImage(id, "https://res.cloudinary.com/daze-test/image/upload/f_auto,q_auto/v1/" + other + ".webp");
        removeOnlyImage(id);
        assertThat(cloudinary.destroyed()).isEmpty();
    }

    @Test
    void photoOnAnotherProductIsNotDestroyed() throws Exception {
        String publicId = "daze/products/shared" + UUID.randomUUID().toString().substring(0, 8);
        String a = newProduct("DRAFT");
        String b = newProduct("DRAFT");
        addOk(a, publicId, "front");
        addOk(b, publicId, "front");
        removeOnlyImage(a);
        assertThat(cloudinary.destroyed()).isEmpty();
        removeOnlyImage(b); // the last one using it
        assertThat(cloudinary.destroyed()).containsExactly(publicId);
    }

    @Test
    void deletingASeededImageWithoutPublicIdDestroysNothing() throws Exception {
        String id = newProduct("DRAFT");
        UUID imageId = jdbc.sql("insert into product_images (product_id, url, alt, sort_order) values (:p, '/images/x.jpg', 'x', 0) returning id")
                .param("p", UUID.fromString(id)).query(UUID.class).single();
        admin.delete("/api/admin/products/" + id + "/images/" + imageId, null).andExpect(status().isOk());
        assertThat(cloudinary.destroyed()).isEmpty();
    }

    @Test
    void forgedSignatureIs400() throws Exception {
        String id = newProduct("DRAFT");
        Map<String, Object> img = upload("daze/products/a1", 7, "jpg");
        img.put("signature", "0".repeat(40));
        admin.post("/api/admin/products/" + id + "/images", add(img, "x")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("that upload couldn't be verified — try again"));
        // a real signature for a different version
        Map<String, Object> other = upload("daze/products/a1", 7, "jpg");
        other.put("version", 8);
        admin.post("/api/admin/products/" + id + "/images", add(other, "x")).andExpect(status().isBadRequest());
        assertThat(imageCount(id)).isZero();
    }

    @Test
    void otherFolderIs400() throws Exception {
        String id = newProduct("DRAFT");
        for (String publicId : List.of("daze/exchanges/" + UUID.randomUUID() + "/a", "daze/products/../x", "daze/productsX/a",
                "daze/products", "daze/products/", "daze/products//a", "other/a", "daze/products/a.b", "daze/products/a b")) {
            admin.post("/api/admin/products/" + id + "/images", add(upload(publicId, 7, "jpg"), "x"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("that upload couldn't be verified — try again"));
        }
        admin.post("/api/admin/products/" + id + "/images", add(upload("daze/products/a1", 7, "svg"), "x")).andExpect(status().isBadRequest());
        admin.post("/api/admin/products/" + id + "/images", add(upload("daze/products/a1", 7, "gif"), "x")).andExpect(status().isBadRequest());
        assertThat(imageCount(id)).isZero();
    }

    @Test
    void altIsRequired() throws Exception {
        String id = newProduct("DRAFT");
        admin.post("/api/admin/products/" + id + "/images", add(upload("daze/products/a1", 7, "jpg"), " ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.alt").exists());
        admin.post("/api/admin/products/" + id + "/images", add(upload("daze/products/a1", 7, "jpg"), "x".repeat(201))).andExpect(status().isBadRequest());
    }

    @Test
    void reorderMustBeExactPermutation() throws Exception {
        String id = newProduct("DRAFT");
        JsonNode two = addOk(id, "daze/products/a1", "a");
        two = addOk(id, "daze/products/a2", "b");
        String first = two.get(0).get("id").asString();
        String second = two.get(1).get("id").asString();
        String url = "/api/admin/products/" + id + "/images/order";
        String msg = "refresh and try reordering again";
        admin.put(url, Map.of("imageIds", List.of(first))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(msg));
        admin.put(url, Map.of("imageIds", List.of(first, first))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(msg));
        admin.put(url, Map.of("imageIds", List.of(first, second, UUID.randomUUID().toString()))).andExpect(status().isBadRequest());
        admin.put(url, Map.of("imageIds", List.of(first, UUID.randomUUID().toString()))).andExpect(status().isBadRequest());
        // an image of another product
        String other = newProduct("DRAFT");
        String foreign = addOk(other, "daze/products/z1", "z").get(0).get("id").asString();
        admin.put(url, Map.of("imageIds", List.of(first, foreign))).andExpect(status().isBadRequest());
        assertThat(audits(AuditService.Actions.IMAGES_REORDERED, id)).isZero();
    }

    @Test
    void lastImageOfActiveProductStays() throws Exception {
        String id = newProduct("DRAFT");
        String imageId = addOk(id, "daze/products/a1", "a").get(0).get("id").asString();
        publish(id).andExpect(status().isOk());
        admin.delete("/api/admin/products/" + id + "/images/" + imageId, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("a published product needs at least one photo"));
        assertThat(imageCount(id)).isEqualTo(1);
        assertThat(cloudinary.destroyed()).isEmpty();
        // with a second photo the first can go
        addOk(id, "daze/products/a2", "b");
        admin.delete("/api/admin/products/" + id + "/images/" + imageId, null).andExpect(status().isOk());
    }

    @Test
    void thirteenthImageIs409() throws Exception {
        String id = newProduct("DRAFT");
        for (int i = 0; i < 12; i++) {
            addOk(id, "daze/products/p" + i, "photo " + i);
        }
        admin.post("/api/admin/products/" + id + "/images", add(upload("daze/products/p12", 7, "jpg"), "one too many"))
                .andExpect(status().isConflict());
        assertThat(imageCount(id)).isEqualTo(12);
    }

    @Test
    void unknownProductOrImageIs404() throws Exception {
        String id = newProduct("DRAFT");
        admin.post("/api/admin/products/" + UUID.randomUUID() + "/images", add(upload("daze/products/a1", 7, "jpg"), "x")).andExpect(status().isNotFound());
        admin.delete("/api/admin/products/" + id + "/images/" + UUID.randomUUID(), null).andExpect(status().isNotFound());
        admin.patch("/api/admin/products/" + id + "/images/" + UUID.randomUUID(), Map.of("alt", "x")).andExpect(status().isNotFound());
    }

    @Test
    void ticketIsSignedForTheProductFolder() throws Exception {
        String body = admin.post("/api/admin/uploads/product-image", Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.folder").value("daze/products")).andExpect(jsonPath("$.apiKey").value("test-key"))
                .andExpect(jsonPath("$.maxBytes").value(10485760))
                .andExpect(jsonPath("$.allowedFormats").value("jpg,jpeg,png,webp,heic"))
                .andReturn().getResponse().getContentAsString();
        JsonNode t = json.readTree(body);
        assertThat(t.get("uploadUrl").asString()).isEqualTo("https://api.cloudinary.com/v1_1/daze-test/image/upload");
        assertThat(signer.matches(Map.of("allowed_formats", "jpg,jpeg,png,webp,heic", "folder", "daze/products",
                "timestamp", t.get("timestamp").asString()), t.get("signature").asString())).isTrue();
        assertThat(body).doesNotContain("test-secret");
    }

    @Test
    void notConfiguredIs503() throws Exception {
        org.mockito.Mockito.doReturn(false).when(props).configured();
        String id = newProduct("DRAFT");
        admin.post("/api/admin/uploads/product-image", Map.of()).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("photo uploads aren't set up yet"));
        admin.post("/api/admin/products/" + id + "/images", add(upload("daze/products/a1", 7, "jpg"), "x"))
                .andExpect(status().isServiceUnavailable());
    }

    private Map<String, Object> addVideo(String publicId, String format) {
        Map<String, Object> m = add(upload(publicId, 9, format), "a short clip");
        m.put("kind", "VIDEO");
        return m;
    }

    private JsonNode addVideoOk(String productId, String publicId) throws Exception {
        return json.readTree(admin.post("/api/admin/products/" + productId + "/images", addVideo(publicId, "mp4"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void videoTicketHasVideoUrlAndLimits() throws Exception {
        String body = admin.post("/api/admin/uploads/product-media", Map.of("kind", "VIDEO")).andExpect(status().isOk())
                .andExpect(jsonPath("$.folder").value("daze/products")).andExpect(jsonPath("$.maxBytes").value(104857600))
                .andExpect(jsonPath("$.allowedFormats").value("mp4,mov,webm")).andExpect(jsonPath("$.kind").value("VIDEO"))
                .andReturn().getResponse().getContentAsString();
        JsonNode t = json.readTree(body);
        assertThat(t.get("uploadUrl").asString()).isEqualTo("https://api.cloudinary.com/v1_1/daze-test/video/upload");
        assertThat(signer.matches(Map.of("allowed_formats", "mp4,mov,webm", "folder", "daze/products",
                "timestamp", t.get("timestamp").asString()), t.get("signature").asString())).isTrue();
        admin.post("/api/admin/uploads/product-media", Map.of("kind", "IMAGE")).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("IMAGE")).andExpect(jsonPath("$.maxBytes").value(10485760));
        admin.post("/api/admin/uploads/product-media", Map.of("kind", "AUDIO")).andExpect(status().isBadRequest());
    }

    @Test
    void addVideoStoresPosterAndKind() throws Exception {
        String id = newProduct("DRAFT");
        JsonNode out = addVideoOk(id, "daze/products/v1");
        assertThat(out.get(0).get("kind").asString()).isEqualTo("VIDEO");
        assertThat(out.get(0).get("url").asString()).isEqualTo("https://res.cloudinary.com/daze-test/video/upload/q_auto/v9/daze/products/v1.mp4");
        assertThat(out.get(0).get("posterUrl").asString())
                .isEqualTo("https://res.cloudinary.com/daze-test/video/upload/so_0,f_jpg,q_auto/v9/daze/products/v1.jpg");
        // a video needs a video format, and an image can't pass as one
        admin.post("/api/admin/products/" + id + "/images", addVideo("daze/products/v2", "jpg")).andExpect(status().isBadRequest());
        admin.post("/api/admin/products/" + id + "/images", addVideo("daze/exchanges/x/v2", "mp4")).andExpect(status().isBadRequest());
        Map<String, Object> asImage = add(upload("daze/products/v3", 9, "mp4"), "x");
        admin.post("/api/admin/products/" + id + "/images", asImage).andExpect(status().isBadRequest());
        // removing it destroys a video, not an image
        admin.delete("/api/admin/products/" + id + "/images/" + out.get(0).get("id").asString(), null).andExpect(status().isOk());
        assertThat(cloudinary.destroyedVideos()).containsExactly("daze/products/v1");
    }

    @Test
    void fourthVideoIs409() throws Exception {
        String id = newProduct("DRAFT");
        for (int i = 0; i < 3; i++) {
            addVideoOk(id, "daze/products/v" + i);
        }
        admin.post("/api/admin/products/" + id + "/images", addVideo("daze/products/v3", "mp4")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("a product can have up to 3 videos"));
        addOk(id, "daze/products/a1", "photo");
        assertThat(imageCount(id)).isEqualTo(4);
    }

    @Test
    void publishNeedsAnImageNotJustVideo() throws Exception {
        String id = newProduct("DRAFT");
        addVideoOk(id, "daze/products/v1");
        publish(id).andExpect(status().isConflict());
        addOk(id, "daze/products/a1", "photo");
        publish(id).andExpect(status().isOk());
    }

    @Test
    void lastImageCantGoEvenWithVideos() throws Exception {
        String id = newProduct("DRAFT");
        addVideoOk(id, "daze/products/v1");
        String imageId = addOk(id, "daze/products/a1", "photo").get(1).get("id").asString();
        publish(id).andExpect(status().isOk());
        admin.delete("/api/admin/products/" + id + "/images/" + imageId, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("a published product needs at least one photo"));
        assertThat(imageCount(id)).isEqualTo(2);
    }

    @Test
    void productDetailListsMediaWithKind() throws Exception {
        String id = newProduct("DRAFT");
        addVideoOk(id, "daze/products/v1");
        addOk(id, "daze/products/a1", "photo");
        publish(id).andExpect(status().isOk());
        String slug = jdbc.sql("select slug from products where id = :id").param("id", UUID.fromString(id)).query(String.class).single();
        JsonNode detail = json.readTree(client().get("/api/products/" + slug).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(detail.get("images")).hasSize(2);
        assertThat(detail.get("images").get(0).get("kind").asString()).isEqualTo("VIDEO");
        assertThat(detail.get("images").get(0).get("posterUrl").asString()).contains("/video/upload/so_0,f_jpg");
        assertThat(detail.get("images").get(1).get("kind").asString()).isEqualTo("IMAGE");
        // the card thumbnail is the first photo, not the clip
        assertThat(detail.get("image").asString()).endsWith("/daze/products/a1.jpg");
    }
}
