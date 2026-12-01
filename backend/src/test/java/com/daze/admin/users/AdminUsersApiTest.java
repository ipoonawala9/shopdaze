package com.daze.admin.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.admin.auth.RecoveryCodes;
import com.daze.admin.auth.Totp;
import com.daze.audit.AuditService;
import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class AdminUsersApiTest extends AdminTestSupport {

    private static final String ADMINS = "/api/admin/admins";
    private static final String LINK_BASE = "http://localhost:3000/test-admin-path-0123456789";

    @Autowired LoggingEmailSender emails;

    String email;
    String secret;
    UUID id;
    TestClient admin;

    @BeforeEach
    void signIn() throws Exception {
        clock.reset();
        email = uniqueAdminEmail();
        secret = createAdmin(email, ADMIN_PASSWORD);
        id = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
        stepUp(admin, ADMIN_PASSWORD);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static String linkToken(EmailMessage message, String kind) {
        Matcher m = Pattern.compile(Pattern.quote(LINK_BASE + "/" + kind + "/") + "([A-Za-z0-9_-]{43})").matcher(message.html());
        assertThat(m.find()).as("link in email").isTrue();
        assertThat(message.text()).contains(LINK_BASE + "/" + kind + "/" + m.group(1));
        return m.group(1);
    }

    private long audits(String action, String entityId) {
        return jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :actor and entity_id = :e")
                .param("a", action).param("actor", id).param("e", entityId).query(Long.class).single();
    }

    @Test
    void inviteSendsLinkWithAdminPath() throws Exception {
        String invitee = uniqueAdminEmail();
        String body = admin.post(ADMINS + "/invites", Map.of("email", "  " + invitee.toUpperCase() + " "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(invitee))
                .andReturn().getResponse().getContentAsString();
        EmailMessage message = emails.latestTo(invitee).orElseThrow();
        assertThat(message.html()).contains("/test-admin-path-0123456789/invite/");
        String token = linkToken(message, "invite");
        client().get("/api/admin/auth/tokens/" + token).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("INVITE"))
                .andExpect(jsonPath("$.email").value(invitee));

        String inviteId = json.readTree(body).get("id").asString();
        String list = admin.get(ADMINS).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode tree = json.readTree(list);
        assertThat(tree.get("invites").valueStream().map(n -> n.get("id").asString()).toList()).contains(inviteId);
        JsonNode me = tree.get("admins").valueStream().filter(n -> n.get("email").asString().equals(email)).findFirst().orElseThrow();
        assertThat(me.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(me.get("mfaEnabled").asBoolean()).isTrue();
        assertThat(me.get("lastSeenAt").isNull()).isFalse();
        assertThat(me.has("passwordHash")).isFalse();

        // the link carries the token; the audit row doesn't
        assertThat(jdbc.sql("select after::text from audit_log where action = :a and entity_id = :e")
                .param("a", AuditService.Actions.ADMIN_INVITED).param("e", inviteId).query(String.class).single())
                .contains(invitee).doesNotContain(token);
    }

    @Test
    void inviteForExistingAccountIs409() throws Exception {
        admin.post(ADMINS + "/invites", Map.of("email", email))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this email already has a Dazé account — invite a different address"));
        admin.post(ADMINS + "/invites", Map.of("email", "not-an-email")).andExpect(status().isBadRequest());
    }

    @Test
    void writesNeedStepUp() throws Exception {
        TestClient fresh = signInAdmin(email, ADMIN_PASSWORD, secret);
        fresh.get(ADMINS).andExpect(status().isOk());
        fresh.post(ADMINS + "/invites", Map.of("email", uniqueAdminEmail()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        fresh.post(ADMINS + "/" + UUID.randomUUID() + "/revoke", null).andExpect(status().isForbidden());
        fresh.post(ADMINS + "/" + UUID.randomUUID() + "/reset-2fa", null).andExpect(status().isForbidden());
        fresh.delete(ADMINS + "/invites/" + UUID.randomUUID(), null).andExpect(status().isForbidden());
    }

    @Test
    void deletedInviteLinkStopsWorking() throws Exception {
        String invitee = uniqueAdminEmail();
        String inviteId = json.readTree(admin.post(ADMINS + "/invites", Map.of("email", invitee))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asString();
        String token = linkToken(emails.latestTo(invitee).orElseThrow(), "invite");
        admin.delete(ADMINS + "/invites/" + inviteId, null).andExpect(status().isNoContent());
        client().get("/api/admin/auth/tokens/" + token).andExpect(status().isGone());
        admin.delete(ADMINS + "/invites/" + inviteId, null).andExpect(status().isNotFound());
    }

    @Test
    void cannotRevokeSelf() throws Exception {
        admin.post(ADMINS + "/" + id + "/revoke", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("you can't remove yourself"));
        admin.post(ADMINS + "/" + id + "/reset-2fa", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("ask another admin to reset your 2-step verification"));
        admin.get("/api/admin/me").andExpect(status().isOk());
    }

    @Test
    void cannotRevokeLastAdmin() throws Exception {
        String other = uniqueAdminEmail();
        createAdmin(other, ADMIN_PASSWORD);
        UUID otherId = adminId(other);
        // every other active admin, this one included, stops counting (e.g. their 2-step verification was just reset
        // elsewhere), so the other admin is the last one who can still sign in
        List<UUID> changed = jdbc.sql("""
                        update users set mfa_enabled = false
                        where role = 'ADMIN' and status = 'ACTIVE' and mfa_enabled and deleted_at is null and id <> :keep
                        returning id""").param("keep", otherId).query(UUID.class).list();
        try {
            admin.post(ADMINS + "/" + otherId + "/revoke", null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("there must always be at least one admin"));
            assertThat(jdbc.sql("select status from users where id = :id").param("id", otherId).query(String.class).single())
                    .isEqualTo("ACTIVE");
        } finally {
            jdbc.sql("update users set mfa_enabled = true where id in (:ids)").param("ids", changed).update();
        }
    }

    @Test
    void revokeEndsTheirSessions() throws Exception {
        String other = uniqueAdminEmail();
        String otherSecret = createAdmin(other, ADMIN_PASSWORD);
        UUID otherId = adminId(other);
        TestClient theirs = signInAdmin(other, ADMIN_PASSWORD, otherSecret);
        theirs.get("/api/admin/me").andExpect(status().isOk());

        admin.post(ADMINS + "/" + otherId + "/revoke", null).andExpect(status().isNoContent());
        theirs.get("/api/admin/me").andExpect(status().isUnauthorized());
        assertThat(jdbc.sql("select status from users where id = :id").param("id", otherId).query(String.class).single())
                .isEqualTo("DISABLED");
        client().post("/api/admin/auth/login", Map.of("email", other, "password", ADMIN_PASSWORD))
                .andExpect(status().isUnauthorized());
        admin.post(ADMINS + "/" + UUID.randomUUID() + "/revoke", null).andExpect(status().isNotFound());
    }

    @Test
    void reset2faBlocksSignInUntilReenrolled() throws Exception {
        String other = uniqueAdminEmail();
        String otherSecret = createAdmin(other, ADMIN_PASSWORD);
        UUID otherId = adminId(other);
        List<String> oldCodes = giveRecoveryCodes(other);
        TestClient theirs = signInAdmin(other, ADMIN_PASSWORD, otherSecret);

        admin.post(ADMINS + "/" + otherId + "/reset-2fa", null).andExpect(status().isNoContent());
        theirs.get("/api/admin/me").andExpect(status().isUnauthorized());
        assertThat(jdbc.sql("select count(*) from admin_recovery_codes where user_id = :id").param("id", otherId)
                .query(Long.class).single()).isZero();
        TestClient c = client();
        c.post("/api/admin/auth/login", Map.of("email", other, "password", ADMIN_PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENROL_REQUIRED"));

        EmailMessage message = emails.latestTo(other).orElseThrow();
        String token = linkToken(message, "setup");
        c.get("/api/admin/auth/tokens/" + token).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("ENROL"));
        String started = c.post("/api/admin/auth/enrol/start", Map.of("token", token, "password", ADMIN_PASSWORD))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String newSecret = json.readTree(started).get("secret").asString();
        assertThat(newSecret).isNotEqualTo(otherSecret);
        c.post("/api/admin/auth/enrol/finish", Map.of("token", token, "code", Totp.code(newSecret, Totp.step(clock.instant()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodes.length()").value(10));
        c.get("/api/admin/me").andExpect(status().isOk()).andExpect(jsonPath("$.email").value(other));
        List<String> hashes = jdbc.sql("select code_hash from admin_recovery_codes where user_id = :id").param("id", otherId)
                .query(String.class).list();
        assertThat(hashes).hasSize(10).doesNotContainAnyElementsOf(oldCodes.stream().map(RecoveryCodes::hash).toList());
    }

    @Test
    void regenerateRecoveryCodesReplacesOld() throws Exception {
        List<String> old = giveRecoveryCodes(email);
        String body = admin.post("/api/admin/me/recovery-codes", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> fresh = new ArrayList<>();
        json.readTree(body).get("recoveryCodes").forEach(n -> fresh.add(n.asString()));
        assertThat(fresh).hasSize(10).doesNotContainAnyElementsOf(old);
        List<String> hashes = jdbc.sql("select code_hash from admin_recovery_codes where user_id = :id").param("id", id)
                .query(String.class).list();
        assertThat(hashes).containsExactlyInAnyOrderElementsOf(fresh.stream().map(RecoveryCodes::hash).toList());
        admin.get("/api/admin/me").andExpect(jsonPath("$.recoveryCodesLeft").value(10));

        TestClient c = client();
        c.post("/api/admin/auth/login", Map.of("email", email, "password", ADMIN_PASSWORD)).andExpect(status().isOk());
        c.post("/api/admin/auth/verify", Map.of("code", old.get(0))).andExpect(status().isUnauthorized());
    }

    @Test
    void everyWriteAudited() throws Exception {
        String invitee = uniqueAdminEmail();
        String inviteId = json.readTree(admin.post(ADMINS + "/invites", Map.of("email", invitee))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asString();
        assertThat(audits(AuditService.Actions.ADMIN_INVITED, inviteId)).isEqualTo(1);
        admin.delete(ADMINS + "/invites/" + inviteId, null).andExpect(status().isNoContent());
        assertThat(audits(AuditService.Actions.ADMIN_INVITE_REVOKED, inviteId)).isEqualTo(1);

        String other = uniqueAdminEmail();
        createAdmin(other, ADMIN_PASSWORD);
        UUID otherId = adminId(other);
        admin.post(ADMINS + "/" + otherId + "/reset-2fa", null).andExpect(status().isNoContent());
        assertThat(audits(AuditService.Actions.ADMIN_2FA_RESET, otherId.toString())).isEqualTo(1);
        admin.post(ADMINS + "/" + otherId + "/revoke", null).andExpect(status().isNoContent());
        assertThat(audits(AuditService.Actions.ADMIN_REVOKED, otherId.toString())).isEqualTo(1);

        admin.post("/api/admin/me/recovery-codes", null).andExpect(status().isOk());
        assertThat(audits(AuditService.Actions.RECOVERY_CODES_REGENERATED, id.toString())).isEqualTo(1);

        List<String> payloads = jdbc.sql("""
                        select coalesce(before::text, '') || coalesce(after::text, '') from audit_log
                        where admin_user_id = :actor""").param("actor", id).query(String.class).list();
        assertThat(payloads).noneMatch(p -> p.toLowerCase().contains("secret") || p.toLowerCase().contains("token")
                || p.toLowerCase().contains("hash") || p.toLowerCase().contains("password"));
    }
}
