package com.daze.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService.Actions;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class AuditApiTest extends AdminTestSupport {

    @Autowired AuditService audit;

    private TestClient admin;
    private UUID actor;

    @BeforeEach
    void setUp() throws Exception {
        String email = uniqueAdminEmail();
        actor = null;
        admin = signInAdmin(email, ADMIN_PASSWORD, createAdmin(email, ADMIN_PASSWORD));
        actor = adminId(email);
    }

    private JsonNode get(String query) throws Exception {
        return json.readTree(admin.get("/api/admin/audit?" + query).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void filtersByEntity() throws Exception {
        String entityId = "T8-" + UUID.randomUUID();
        audit.recordNow(actor, Actions.ORDER_VIEWED, "t8order", entityId, null, null);
        audit.recordNow(actor, Actions.CUSTOMER_VIEWED, "t8user", entityId, null, Map.of("status", "ACTIVE", "password", "nope"));
        audit.recordNow(actor, Actions.CUSTOMER_VIEWED, "t8user", "other-" + entityId, null, null);

        JsonNode byEntity = get("entity=t8user&entityId=" + entityId);
        assertThat(byEntity.path("total").asLong()).isEqualTo(1);
        assertThat(byEntity.path("size").asInt()).isEqualTo(50);
        JsonNode e = byEntity.path("items").get(0);
        assertThat(e.path("action").asString()).isEqualTo(Actions.CUSTOMER_VIEWED);
        assertThat(e.path("actorId").asString()).isEqualTo(actor.toString());
        assertThat(e.path("after").path("status").asString()).isEqualTo("ACTIVE");
        assertThat(e.path("after").has("password")).isFalse();

        assertThat(get("entityId=" + entityId).path("total").asLong()).isEqualTo(2);
        assertThat(get("action=ORDER_VIEWED&entityId=" + entityId).path("total").asLong()).isEqualTo(1);
        assertThat(get("actor=" + UUID.randomUUID() + "&entityId=" + entityId).path("total").asLong()).isZero();
        assertThat(get("actor=" + actor + "&entityId=" + entityId).path("total").asLong()).isEqualTo(2);
        assertThat(get("from=2999-01-01&entityId=" + entityId).path("total").asLong()).isZero();
        assertThat(get("to=2999-01-01&entityId=" + entityId).path("total").asLong()).isEqualTo(2);
        admin.get("/api/admin/audit?actor=nope").andExpect(status().isBadRequest());
        admin.get("/api/admin/audit?from=yesterday").andExpect(status().isBadRequest());
    }

    @Test
    void noWriteMethods() throws Exception {
        admin.post("/api/admin/audit", Map.of("action", "X")).andExpect(status().isMethodNotAllowed());
        admin.put("/api/admin/audit", Map.of("action", "X")).andExpect(status().isMethodNotAllowed());
        admin.delete("/api/admin/audit", null).andExpect(status().isMethodNotAllowed());
        admin.patch("/api/admin/audit", Map.of()).andExpect(status().isMethodNotAllowed());
    }
}
