package com.daze.admin.exchanges;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService.Actions;
import com.daze.settings.SettingsService;
import com.daze.shipment.ShipmentService;
import com.daze.shipment.ShipmentTracker;
import com.daze.support.AdminTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import com.daze.support.LiveShipping;
import com.daze.support.Shipping;
import com.daze.support.TestClient;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class AdminExchangesApiTest extends AdminTestSupport {

    @Autowired ShipmentService shipments;
    @Autowired ShipmentTracker tracker;
    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;

    private UUID actor;
    private TestClient admin;
    private TestClient customer;
    private String number;
    private UUID requestId;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        LiveShipping.on(jdbc, settings, caches, delhivery);
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);

        customer = verified();
        var placed = Checkouts.place(customer, json, "avocado-set", "M", 2);
        Checkouts.pay(customer, placed);
        number = placed.number();
        String waybill = shipments.create(number).waybill();
        tracker.apply(Shipping.delivered(waybill, clock.instant()));
        String itemId = json.readTree(customer.get("/api/account/orders/" + number).andReturn().getResponse().getContentAsString())
                .path("items").get(0).path("id").asString();
        Map<String, Object> body = new HashMap<>();
        body.put("itemId", itemId);
        body.put("size", "L");
        body.put("qty", 1);
        body.put("reason", "a little tight on the waist");
        String res = customer.post("/api/account/orders/" + number + "/exchanges", body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        requestId = UUID.fromString(json.readTree(res).path("id").asString());
    }

    @AfterEach
    void cleanUp() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
        Fixtures.resetInventory(jdbc);
        clock.reset();
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long audits(String action) {
        return jdbc.sql("select count(*) from audit_log where admin_user_id = :a and action = :act and entity_id = :e")
                .param("a", actor).param("act", action).param("e", requestId.toString()).query(Long.class).single();
    }

    private String requestStatus() {
        return jdbc.sql("select status from exchange_requests where id = :id").param("id", requestId).query(String.class).single();
    }

    @Test
    void queueShowsRequestedWithPhotos() throws Exception {
        jdbc.sql("update exchange_requests set photos = cast(:p as jsonb) where id = :id")
                .param("p", "[{\"publicId\":\"a\",\"url\":\"https://img.test/1.jpg\"},{\"publicId\":\"b\",\"url\":\"https://img.test/2.jpg\"},{\"publicId\":\"c\",\"url\":\"https://img.test/3.jpg\"}]")
                .param("id", requestId).update();
        JsonNode page = body(admin.get("/api/admin/exchanges").andExpect(status().isOk()));
        JsonNode mine = null;
        for (JsonNode n : page.path("items")) {
            if (n.path("id").asString().equals(requestId.toString())) mine = n;
        }
        assertThat(mine).isNotNull();
        assertThat(mine.path("orderNumber").asString()).isEqualTo(number);
        assertThat(mine.path("customerName").asString()).isEqualTo("Riya Sharma");
        assertThat(mine.path("productName").asString()).isNotBlank();
        assertThat(mine.path("fromSize").asString()).isEqualTo("M");
        assertThat(mine.path("toSize").asString()).isEqualTo("L");
        assertThat(mine.path("qty").asInt()).isEqualTo(1);
        assertThat(mine.path("reason").asString()).isEqualTo("a little tight on the waist");
        assertThat(mine.path("status").asString()).isEqualTo("REQUESTED");
        assertThat(mine.path("replacementNumber").isNull()).isTrue();
        assertThat(mine.path("photoUrls").size()).isEqualTo(3);
        assertThat(mine.path("photoUrls").get(0).asString()).isEqualTo("https://img.test/1.jpg");
        assertThat(mine.path("photoUrls").get(2).asString()).isEqualTo("https://img.test/3.jpg");
        assertThat(page.path("size").asInt()).isEqualTo(25);

        // other statuses are filtered out, unknown ones refused
        assertThat(body(admin.get("/api/admin/exchanges?status=APPROVED")).path("items").toString()).doesNotContain(requestId.toString());
        admin.get("/api/admin/exchanges?status=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void approveCreatesReplacementAndAudits() throws Exception {
        jdbc.sql("update exchange_requests set photos = cast(:p as jsonb) where id = :id")
                .param("p", "[{\"publicId\":\"a\",\"url\":\"https://img.test/1.jpg\"}]").param("id", requestId).update();
        JsonNode row = body(admin.post("/api/admin/exchanges/" + requestId + "/approve", Map.of("note", "looks fine")).andExpect(status().isOk()));
        assertThat(row.path("status").asString()).isEqualTo("APPROVED");
        assertThat(row.path("replacementNumber").asString()).isNotBlank();
        assertThat(row.path("photoUrls").get(0).asString()).isEqualTo("https://img.test/1.jpg");
        assertThat(requestStatus()).isEqualTo("APPROVED");
        assertThat(audits(Actions.EXCHANGE_APPROVED)).isEqualTo(1);

        admin.post("/api/admin/exchanges/" + requestId + "/received", Map.of()).andExpect(status().isOk());
        assertThat(requestStatus()).isEqualTo("RECEIVED");
        assertThat(audits(Actions.EXCHANGE_RECEIVED)).isEqualTo(1);
        // already received: a second decision conflicts and adds no audit row
        admin.post("/api/admin/exchanges/" + requestId + "/received", Map.of()).andExpect(status().isConflict());
        assertThat(audits(Actions.EXCHANGE_RECEIVED)).isEqualTo(1);
    }

    @Test
    void cancelAndRejectAreAudited() throws Exception {
        admin.post("/api/admin/exchanges/" + requestId + "/approve", Map.of()).andExpect(status().isOk());
        admin.post("/api/admin/exchanges/" + requestId + "/cancel", Map.of("reason", "customer changed her mind")).andExpect(status().isOk());
        assertThat(requestStatus()).isEqualTo("CANCELLED");
        assertThat(audits(Actions.EXCHANGE_CANCELLED)).isEqualTo(1);
        admin.post("/api/admin/exchanges/" + UUID.randomUUID() + "/reject", Map.of("reason", "worn and washed")).andExpect(status().isNotFound());
    }

    @Test
    void rejectNeedsReason() throws Exception {
        admin.post("/api/admin/exchanges/" + requestId + "/reject", Map.of("reason", "  ")).andExpect(status().isBadRequest());
        admin.post("/api/admin/exchanges/" + requestId + "/reject", Map.of("reason", "no")).andExpect(status().isBadRequest());
        assertThat(requestStatus()).isEqualTo("REQUESTED");
        assertThat(audits(Actions.EXCHANGE_REJECTED)).isZero();

        admin.post("/api/admin/exchanges/" + requestId + "/reject", Map.of("reason", "worn and washed")).andExpect(status().isOk());
        assertThat(requestStatus()).isEqualTo("REJECTED");
        assertThat(audits(Actions.EXCHANGE_REJECTED)).isEqualTo(1);
    }

    @Test
    void approveWhenSoldOutIs409AndAuditsNothing() throws Exception {
        jdbc.sql("update product_variants set stock = 0 where product_id = (select id from products where slug = 'avocado-set') and size = 'L'").update();
        admin.post("/api/admin/exchanges/" + requestId + "/approve", Map.of()).andExpect(status().isConflict());
        assertThat(requestStatus()).isEqualTo("REQUESTED");
        assertThat(audits(Actions.EXCHANGE_APPROVED)).isZero();
        assertThat(jdbc.sql("select count(*) from orders where exchange_of = (select id from orders where number = :n)").param("n", number).query(Long.class).single()).isZero();
    }
}
