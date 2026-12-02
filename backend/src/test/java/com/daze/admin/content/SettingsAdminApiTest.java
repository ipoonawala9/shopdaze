package com.daze.admin.content;

import static com.daze.support.Fixtures.resetInventory;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.settings.SettingsService;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestBeans.RecordingRevalidator;
import com.daze.support.TestClient;
import java.time.Instant;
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

class SettingsAdminApiTest extends AdminTestSupport {

    private static final String SETTINGS = "/api/admin/settings";

    @Autowired SettingsService settings;
    @Autowired RecordingRevalidator revalidator;

    UUID actor;
    String email;
    String secret;
    TestClient admin;
    String originalShipping;
    String originalBusiness;

    @BeforeEach
    void signIn() throws Exception {
        clock.reset();
        email = uniqueAdminEmail();
        secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
        stepUp(admin, ADMIN_PASSWORD);
        revalidator.clear();
        originalShipping = jdbc.sql("select value::text from site_settings where key = 'shipping'").query(String.class).single();
        originalBusiness = jdbc.sql("select value::text from site_settings where key = 'business'").query(String.class).single();
    }

    @AfterEach
    void restore() {
        jdbc.sql("update site_settings set value = cast(:v as jsonb) where key = 'shipping'").param("v", originalShipping).update();
        jdbc.sql("update site_settings set value = cast(:v as jsonb) where key = 'business'").param("v", originalBusiness).update();
        settings.evict();
        resetInventory(jdbc);
    }

    private static Map<String, Object> shipping(long standard) {
        Map<String, Object> m = new HashMap<>();
        m.put("standardFeePaise", standard);
        m.put("expressFeePaise", 19900);
        m.put("freeShippingThresholdPaise", null);
        m.put("markupPaise", 0);
        m.put("originPincode", null);
        m.put("pickupLocation", null);
        m.put("returnAddress", null);
        m.put("packageLengthCm", 30);
        m.put("packageBreadthCm", 25);
        m.put("packageHeightCm", 5);
        return m;
    }

    private static Map<String, Object> business(boolean gst) {
        Map<String, Object> m = new HashMap<>();
        m.put("legalName", "Dazé Clothing LLP");
        m.put("registeredAddress", "12 Linking Road, Bandra West, Mumbai 400050");
        m.put("registrationLine", "LLPIN: AAB-1234");
        m.put("gstEnabled", gst);
        m.put("gstin", "27ABCDE1234F1Z5");
        return m;
    }

    private ResultActions saveShipping(Map<String, Object> form) throws Exception {
        return put("shipping", form, updatedAt("shipping"));
    }

    private ResultActions saveBusiness(Map<String, Object> form) throws Exception {
        return put("business", form, updatedAt("business"));
    }

    private ResultActions put(String doc, Map<String, Object> form, String expectedUpdatedAt) throws Exception {
        Map<String, Object> body = new HashMap<>(form);
        body.put("expectedUpdatedAt", expectedUpdatedAt);
        return admin.put(SETTINGS + "/" + doc, body);
    }

    private String updatedAt(String doc) throws Exception {
        return json.readTree(admin.get(SETTINGS).andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .path(doc).path("updatedAt").asString("");
    }

    private void staleIs409(String doc, Map<String, Object> first, Map<String, Object> second, String other) throws Exception {
        String opened = updatedAt(doc);
        String otherOpened = updatedAt(other);
        String next = json.readTree(put(doc, first, opened).andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .path("updatedAt").asString();
        assertThat(Instant.parse(next)).isAfter(Instant.parse(opened));
        put(doc, second, opened).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("these settings changed since you opened them — reload to see the latest"));
        assertThat(updatedAt(doc)).isEqualTo(next);
        assertThat(updatedAt(other)).isEqualTo(otherOpened); // each document has its own version
        put(doc, second, next).andExpect(status().isOk());
        put(doc, second, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.expectedUpdatedAt").exists());
    }

    @Test
    void staleShippingSettingsIs409() throws Exception {
        staleIs409("shipping", shipping(4900), shipping(5900), "business");
        assertThat(settings.shipping().standardFeePaise()).isEqualTo(5900);
    }

    @Test
    void staleBusinessSettingsIs409() throws Exception {
        Map<String, Object> second = business(false);
        second.put("legalName", "Dazé Two LLP");
        staleIs409("business", business(false), second, "shipping");
        assertThat(settings.business().legalName()).isEqualTo("Dazé Two LLP");
    }

    @Test
    void readsBoth() throws Exception {
        admin.get(SETTINGS).andExpect(status().isOk())
                .andExpect(jsonPath("$.shipping.standardFeePaise").value(9900))
                .andExpect(jsonPath("$.business.legalName").value("Dazé"))
                .andExpect(jsonPath("$.business.gstEnabled").value(false));
    }

    @Test
    void needsStepUp() throws Exception {
        TestClient fresh = signInAdmin(email, ADMIN_PASSWORD, secret);
        fresh.get(SETTINGS).andExpect(status().isOk());
        fresh.put(SETTINGS + "/shipping", shipping(4900))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        fresh.put(SETTINGS + "/business", business(false))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        assertThat(settings.shipping().standardFeePaise()).isEqualTo(9900);
        assertThat(settings.business().legalName()).isEqualTo("Dazé");
    }

    @Test
    void gstEnableRefused() throws Exception {
        saveBusiness(business(true)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("GST invoices aren't built yet — leave this off until the developer adds them"));
        assertThat(settings.business().gstEnabled()).isFalse();
    }

    @Test
    void businessSavesAndShowsInFooter() throws Exception {
        client().get("/api/site").andExpect(jsonPath("$.footer.legalName").value("Dazé")); // warm the cache
        Map<String, Object> b = business(false);
        b.put("gstin", "27abcde1234f1z5");
        saveBusiness(b).andExpect(status().isOk())
                .andExpect(jsonPath("$.gstin").value("27ABCDE1234F1Z5"));
        client().get("/api/site").andExpect(status().isOk())
                .andExpect(jsonPath("$.footer.legalName").value("Dazé Clothing LLP"))
                .andExpect(jsonPath("$.footer.registeredAddress").value("12 Linking Road, Bandra West, Mumbai 400050"))
                .andExpect(jsonPath("$.footer.registrationLine").value("LLPIN: AAB-1234"));
        assertThat(revalidator.tags()).contains("catalog");

        Map<String, Object> bad = business(false);
        bad.put("legalName", " ");
        bad.put("gstin", "27ABCDE1234F1Z");
        bad.put("registrationLine", "x".repeat(121));
        bad.put("registeredAddress", "x".repeat(301));
        saveBusiness(bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.legalName").exists()).andExpect(jsonPath("$.errors.gstin").exists())
                .andExpect(jsonPath("$.errors.registrationLine").exists()).andExpect(jsonPath("$.errors.registeredAddress").exists());
    }

    @Test
    void badPincodeIs400() throws Exception {
        Map<String, Object> s = shipping(4900);
        s.put("originPincode", "012345");
        saveShipping(s).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.originPincode").exists());
        assertThat(settings.shipping().standardFeePaise()).isEqualTo(9900);
    }

    @Test
    void shippingLimits() throws Exception {
        Map<String, Object> s = shipping(1_000_001);
        s.put("expressFeePaise", -1);
        s.put("freeShippingThresholdPaise", -5);
        s.put("markupPaise", 100_001);
        s.put("pickupLocation", "x".repeat(81));
        s.put("returnAddress", "x".repeat(301));
        s.put("packageLengthCm", 0);
        s.put("packageBreadthCm", 201);
        saveShipping(s).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.standardFeePaise").exists()).andExpect(jsonPath("$.errors.expressFeePaise").exists())
                .andExpect(jsonPath("$.errors.freeShippingThresholdPaise").exists()).andExpect(jsonPath("$.errors.markupPaise").exists())
                .andExpect(jsonPath("$.errors.pickupLocation").exists()).andExpect(jsonPath("$.errors.returnAddress").exists())
                .andExpect(jsonPath("$.errors.packageLengthCm").exists()).andExpect(jsonPath("$.errors.packageBreadthCm").exists());
    }

    @Test
    void newFlatFeeUsedAtCheckoutAtOnce() throws Exception {
        TestClient shopper = verified();
        shopper.put("/api/account/cart", Map.of("items", List.of(Map.of("slug", "avocado-set", "size", "M", "qty", 1))))
                .andExpect(status().isOk());
        shopper.post("/api/account/checkout/quote", Map.of("pincode", "400050")).andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingFee").value(9900));

        Map<String, Object> s = shipping(4900);
        s.put("originPincode", "");
        s.put("pickupLocation", "  ");
        saveShipping(s).andExpect(status().isOk())
                .andExpect(jsonPath("$.standardFeePaise").value(4900))
                .andExpect(jsonPath("$.originPincode").doesNotExist());

        shopper.post("/api/account/checkout/quote", Map.of("pincode", "400050")).andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingFee").value(4900));
    }

    @Test
    void audited() throws Exception {
        saveShipping(shipping(5900)).andExpect(status().isOk());
        saveBusiness(business(false)).andExpect(status().isOk());
        List<String> rows = jdbc.sql("""
                        select jsonb_build_object('id', entity_id, 'before', before, 'after', after)::text from audit_log
                        where action = :a and admin_user_id = :u order by created_at, entity_id""")
                .param("a", AuditService.Actions.SETTINGS_UPDATED).param("u", actor).query(String.class).list();
        assertThat(rows).hasSize(2);
        JsonNode ship = rows.stream().map(json::readTree).filter(n -> n.get("id").asString().equals("shipping")).findFirst().orElseThrow();
        assertThat(ship.get("before").get("standardFeePaise").asLong()).isEqualTo(9900);
        assertThat(ship.get("after").get("standardFeePaise").asLong()).isEqualTo(5900);
        JsonNode biz = rows.stream().map(json::readTree).filter(n -> n.get("id").asString().equals("business")).findFirst().orElseThrow();
        assertThat(biz.get("after").get("legalName").asString()).isEqualTo("Dazé Clothing LLP");
    }
}
