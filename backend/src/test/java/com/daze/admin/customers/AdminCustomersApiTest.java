package com.daze.admin.customers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService.Actions;
import com.daze.support.AdminTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.TestClient;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class AdminCustomersApiTest extends AdminTestSupport {

    private UUID actor;
    private TestClient admin;
    private String adminEmail;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        adminEmail = uniqueAdminEmail();
        String secret = createAdmin(adminEmail, ADMIN_PASSWORD);
        actor = adminId(adminEmail);
        admin = signInAdmin(adminEmail, ADMIN_PASSWORD, secret);
    }

    @AfterEach
    void cleanUp() {
        Fixtures.resetInventory(jdbc);
        clock.reset();
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private UUID userId(String email) {
        return jdbc.sql("select id from users where email = :e").param("e", email).query(UUID.class).single();
    }

    private long audits(String action, UUID target) {
        return jdbc.sql("select count(*) from audit_log where admin_user_id = :a and action = :act and entity_id = :e")
                .param("a", actor).param("act", action).param("e", target.toString()).query(Long.class).single();
    }

    private JsonNode search(String q) throws Exception {
        return body(admin.get("/api/admin/customers?q=" + q).andExpect(status().isOk()));
    }

    @Test
    void searchEscapesWildcards() throws Exception {
        TestClient c = verified();
        String email = Checkouts.email(c, json);
        String part = email.substring(2, email.indexOf('@'));
        JsonNode found = search(part.toUpperCase());
        assertThat(found.path("total").asLong()).isEqualTo(1);
        JsonNode row = found.path("items").get(0);
        assertThat(row.path("email").asString()).isEqualTo(email);
        assertThat(row.path("fullName").asString()).isEqualTo("Riya Sharma");
        assertThat(row.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(row.path("verified").asBoolean()).isTrue();
        assertThat(row.path("orderCount").asInt()).isZero();
        assertThat(row.path("spentPaise").asLong()).isZero();
        // an unescaped "_" would match every customer
        assertThat(search("_").path("total").asLong()).isZero();
        assertThat(search("zz-no-such-customer").path("total").asLong()).isZero();
    }

    @Test
    void spentIsPaidSalesMinusRefunds() throws Exception {
        TestClient c = verified();
        String email = Checkouts.email(c, json);
        var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
        Checkouts.pay(c, placed);
        Checkouts.place(c, json, "lemonade-set", "S", 1); // unpaid: not counted
        UUID order = jdbc.sql("select id from orders where number = :n").param("n", placed.number()).query(UUID.class).single();
        String payment = jdbc.sql("select razorpay_payment_id from orders where id = :id").param("id", order).query(String.class).single();
        jdbc.sql("insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind) values (:o, :p, 10000, 'x', 'SUCCEEDED', 'MANUAL')")
                .param("o", order).param("p", payment).update();
        jdbc.sql("insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind) values (:o, :p, 5000, 'x', 'FAILED', 'MANUAL')")
                .param("o", order).param("p", payment).update();
        JsonNode found = search(email);
        assertThat(found.toString()).contains(email);
        JsonNode row = found.path("items").get(0);
        assertThat(row.path("orderCount").asInt()).isEqualTo(1);
        assertThat(row.path("spentPaise").asLong()).isEqualTo(placed.amount() - 10000);
    }

    @Test
    void viewIsAudited() throws Exception {
        TestClient c = verified();
        String email = Checkouts.email(c, json);
        UUID id = userId(email);
        var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
        Checkouts.pay(c, placed);
        c.post("/api/account/addresses", Fixtures.addressBody());

        JsonNode d = body(admin.get("/api/admin/customers/" + id).andExpect(status().isOk()));
        assertThat(d.path("profile").path("email").asString()).isEqualTo(email);
        assertThat(d.path("profile").path("spentPaise").asLong()).isEqualTo(placed.amount());
        assertThat(d.path("orders").size()).isEqualTo(1);
        assertThat(d.path("orders").get(0).path("number").asString()).isEqualTo(placed.number());
        assertThat(d.has("addresses")).isTrue();
        assertThat(audits(Actions.CUSTOMER_VIEWED, id)).isEqualTo(1);
        admin.get("/api/admin/customers/" + id).andExpect(status().isOk());
        assertThat(audits(Actions.CUSTOMER_VIEWED, id)).isEqualTo(2);
        admin.get("/api/admin/customers/" + UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void disableEndsSessionsAndBlocksLogin() throws Exception {
        TestClient c = verified();
        String email = Checkouts.email(c, json);
        UUID id = userId(email);
        c.get("/api/account/me").andExpect(status().isOk());

        admin.post("/api/admin/customers/" + id + "/disable", Map.of("reason", "ab")).andExpect(status().isBadRequest());
        admin.post("/api/admin/customers/" + id + "/disable", Map.of("reason", "chargeback abuse")).andExpect(status().isOk());
        assertThat(audits(Actions.CUSTOMER_DISABLED, id)).isEqualTo(1);
        c.get("/api/account/me").andExpect(status().isUnauthorized());
        client().post("/api/auth/login", Map.of("email", email, "password", "summer-in-goa-2026")).andExpect(status().isUnauthorized());

        admin.post("/api/admin/customers/" + id + "/enable", Map.of()).andExpect(status().isOk());
        assertThat(audits(Actions.CUSTOMER_ENABLED, id)).isEqualTo(1);
        client().post("/api/auth/login", Map.of("email", email, "password", "summer-in-goa-2026")).andExpect(status().isOk());
    }

    @Test
    void adminAccountsAreNotCustomers() throws Exception {
        UUID adminUser = adminId(adminEmail);
        assertThat(search(adminEmail).path("total").asLong()).isZero();
        admin.get("/api/admin/customers/" + adminUser).andExpect(status().isNotFound());
        admin.post("/api/admin/customers/" + adminUser + "/disable", Map.of("reason", "should not work")).andExpect(status().isNotFound());
        assertThat(jdbc.sql("select status from users where id = :id").param("id", adminUser).query(String.class).single()).isEqualTo("ACTIVE");
        assertThat(audits(Actions.CUSTOMER_VIEWED, adminUser)).isZero();
    }

    @Test
    void deletedAccountShowsAsDeleted() throws Exception {
        TestClient c = verified();
        UUID id = userId(Checkouts.email(c, json));
        jdbc.sql("update users set deleted_at = now(), status = 'DISABLED', full_name = 'Deleted user', email = :e where id = :id")
                .param("e", "deleted-" + id + "@deleted.invalid").param("id", id).update();
        JsonNode d = body(admin.get("/api/admin/customers/" + id).andExpect(status().isOk()));
        assertThat(d.path("profile").path("fullName").asString()).isEqualTo("deleted account");
        admin.post("/api/admin/customers/" + id + "/enable", Map.of()).andExpect(status().isOk());
        assertThat(jdbc.sql("select status from users where id = :id").param("id", id).query(String.class).single()).isEqualTo("DISABLED");
    }
}
