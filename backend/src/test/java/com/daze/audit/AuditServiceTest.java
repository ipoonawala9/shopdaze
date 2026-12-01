package com.daze.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.ApiTestSupport;
import com.daze.audit.dto.AuditEntry;
import com.daze.audit.dto.AuditFilter;
import com.daze.common.PageResult;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

class AuditServiceTest extends ApiTestSupport {

    @Autowired AuditService audit;
    @Autowired AuditQuery query;
    @Autowired TransactionTemplate tx;

    private UUID admin() {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into users (id, email, password_hash, full_name, role) values (?, ?, 'x', 'Admin', 'ADMIN')")
                .param(id).param(uniqueEmail()).update();
        return id;
    }

    private long count(String entity) {
        return jdbc.sql("select count(*) from audit_log where entity = ?").param(entity).query(Long.class).single();
    }

    @Test
    void recordsInsideCallerTransaction() {
        UUID actor = admin();
        String entity = "e-" + UUID.randomUUID();
        tx.executeWithoutResult(s -> audit.record(actor, AuditService.Actions.PRODUCT_CREATED, entity, "1", null, Map.of("name", "x")));
        assertThat(count(entity)).isEqualTo(1);
    }

    @Test
    void rollsBackWithCaller() {
        UUID actor = admin();
        String entity = "e-" + UUID.randomUUID();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            audit.record(actor, AuditService.Actions.PRODUCT_CREATED, entity, "1", null, null);
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(count(entity)).isZero();
    }

    @Test
    void outsideTransactionThrows() {
        assertThatThrownBy(() -> audit.record(admin(), "X", "e", "1", null, null))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void recordNowWorksWithoutTransaction() {
        String entity = "e-" + UUID.randomUUID();
        audit.recordNow(admin(), AuditService.Actions.ADMIN_SIGNED_IN, entity, null, null, null);
        assertThat(count(entity)).isEqualTo(1);
    }

    @Test
    void redactsSecretKeysAtAnyDepth() {
        String entity = "e-" + UUID.randomUUID();
        Map<String, Object> after = Map.of("name", "x", "passwordHash", "y", "nested", Map.of("totpSecret", "z"));
        audit.recordNow(admin(), "X", entity, null, null, after);
        String stored = jdbc.sql("select after::text from audit_log where entity = ?").param(entity).query(String.class).single();
        assertThat(json.readTree(stored)).isEqualTo(json.readTree("{\"name\":\"x\",\"nested\":{}}"));
    }

    @Test
    void keepsOrdinaryCodeFields() {
        String entity = "e-" + UUID.randomUUID();
        audit.recordNow(admin(), "X", entity, null, null,
                Map.of("hsnCode", "6204", "code", "123456", "recoveryCodes", java.util.List.of("a")));
        String stored = jdbc.sql("select after::text from audit_log where entity = ?").param(entity).query(String.class).single();
        assertThat(json.readTree(stored)).isEqualTo(json.readTree("{\"hsnCode\":\"6204\"}"));
    }

    @Test
    void redactsInsideArrays() {
        String entity = "e-" + UUID.randomUUID();
        audit.recordNow(admin(), "X", entity, null, null,
                Map.of("items", java.util.List.of(Map.of("tokenX", "a", "n", 1))));
        String stored = jdbc.sql("select after::text from audit_log where entity = ?").param(entity).query(String.class).single();
        assertThat(json.readTree(stored)).isEqualTo(json.readTree("{\"items\":[{\"n\":1}]}"));
    }

    @Test
    void appendOnly() {
        String entity = "e-" + UUID.randomUUID();
        audit.recordNow(admin(), "X", entity, null, null, null);
        assertThatThrownBy(() -> jdbc.sql("update audit_log set action='x'").update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from audit_log").update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("truncate audit_log").update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
    }

    @Test
    void searchFiltersAndPages() {
        UUID actor = admin();
        String entity = "e-" + UUID.randomUUID();
        for (int i = 0; i < 52; i++) {
            audit.recordNow(actor, i == 0 ? "OTHER" : "ACT", entity, String.valueOf(i), null, Map.of("i", i));
        }
        PageResult<AuditEntry> p0 = query.search(new AuditFilter(actor, null, entity, null, null, null), 0);
        assertThat(p0.total()).isEqualTo(52);
        assertThat(p0.items()).hasSize(50);
        assertThat(p0.size()).isEqualTo(50);
        assertThat(p0.items().getFirst().entityId()).isEqualTo("51");
        assertThat(p0.items().getFirst().actorEmail()).isNotBlank();
        assertThat(p0.items().getFirst().after().get("i").asInt()).isEqualTo(51);
        assertThat(query.search(new AuditFilter(actor, null, entity, null, null, null), 1).items()).hasSize(2);
        assertThat(query.search(new AuditFilter(null, "OTHER", entity, null, null, null), 0).total()).isEqualTo(1);
        assertThat(query.search(new AuditFilter(null, null, entity, "7", null, null), 0).total()).isEqualTo(1);
        assertThat(query.search(new AuditFilter(actor, null, entity, null, Instant.now().plusSeconds(60), null), 0).total()).isZero();
        assertThat(query.search(new AuditFilter(actor, null, entity, null, null, Instant.now().minusSeconds(3600)), 0).total()).isZero();
    }
}
