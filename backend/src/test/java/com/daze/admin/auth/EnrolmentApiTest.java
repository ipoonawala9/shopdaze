package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class EnrolmentApiTest extends AdminTestSupport {

    private static final String TOKENS = "/api/admin/auth/tokens/";
    private static final String START = "/api/admin/auth/enrol/start";
    private static final String FINISH = "/api/admin/auth/enrol/finish";
    private static final String EXPIRED = "this link has expired — ask for a new one";
    private static final String NEW_PASSWORD = "jasmine-on-the-balcony-7";

    @Autowired AdminTokenService tokens;

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    @AfterEach
    void resetClockAfter() {
        clock.reset();
    }

    private String invite(String email) {
        return tokens.issue(AdminTokenService.INVITE, email, null, null);
    }

    private String start(TestClient c, String token, String password) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("token", token);
        body.put("fullName", "  Meera   Iyer ");
        body.put("password", password);
        String json = c.post(START, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.otpauthUri").value(org.hamcrest.Matchers.startsWith("otpauth://totp/")))
                .andReturn().getResponse().getContentAsString();
        return this.json.readTree(json).get("secret").asString();
    }

    private String currentCode(String secret) {
        return com.daze.admin.auth.Totp.code(secret, com.daze.admin.auth.Totp.step(clock.instant()));
    }

    private List<String> finish(TestClient c, String token, String code) throws Exception {
        String body = c.post(FINISH, Map.of("token", token, "code", code)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> codes = new ArrayList<>();
        for (JsonNode n : json.readTree(body).get("recoveryCodes")) {
            codes.add(n.asString());
        }
        return codes;
    }

    @Test
    void inviteAcceptEnrolSignsIn() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        TestClient c = client();
        c.get(TOKENS + token).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("INVITE"))
                .andExpect(jsonPath("$.email").value(email));
        String secret = start(c, token, NEW_PASSWORD);
        String before = c.sessionValue();
        List<String> codes = finish(c, token, currentCode(secret));
        assertThat(codes).hasSize(10).doesNotHaveDuplicates();
        assertThat(c.sessionValue()).isNotEqualTo(before);
        c.get("/api/admin/me").andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.fullName").value("Meera Iyer"))
                .andExpect(jsonPath("$.recoveryCodesLeft").value(10));

        Map<String, Object> row = jdbc.sql("""
                        select role, status, mfa_enabled, email_verified_at is not null as verified, totp_last_step
                        from users where email = :e""").param("e", email).query().singleRow();
        assertThat(row.get("role")).isEqualTo("ADMIN");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("mfa_enabled")).isEqualTo(true);
        assertThat(row.get("verified")).isEqualTo(true);
        assertThat(row.get("totp_last_step")).isNotNull();
        UUID id = adminId(email);
        assertThat(jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id = :id and entity_id = :sid")
                .param("a", AuditService.Actions.ADMIN_INVITE_ACCEPTED).param("id", id).param("sid", id.toString())
                .query(Long.class).single()).isEqualTo(1);
        // the device is registered without an alert
        assertThat(c.cookie(AdminDeviceService.COOKIE)).isNotNull();

        // the sealed secret works for a normal sign-in later
        signInAdmin(email, NEW_PASSWORD, secret).get("/api/admin/me").andExpect(status().isOk());
    }

    @Test
    void recoveryCodesStoredHashed() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        TestClient c = client();
        String secret = start(c, token, NEW_PASSWORD);
        List<String> codes = finish(c, token, currentCode(secret));
        List<String> hashes = jdbc.sql("select code_hash from admin_recovery_codes where user_id = :id")
                .param("id", adminId(email)).query(String.class).list();
        assertThat(hashes).hasSize(10).allSatisfy(h -> assertThat(h).hasSize(64)).doesNotContainAnyElementsOf(codes);
        assertThat(hashes).containsExactlyInAnyOrderElementsOf(codes.stream().map(RecoveryCodes::hash).toList());
    }

    @Test
    void inviteTokenSingleUse() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        TestClient c = client();
        String secret = start(c, token, NEW_PASSWORD);
        finish(c, token, currentCode(secret));
        c.post(FINISH, Map.of("token", token, "code", currentCode(secret)))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.detail").value(EXPIRED));
        client().get(TOKENS + token).andExpect(status().isGone());
        client().post(START, Map.of("token", token, "fullName", "Someone Else", "password", NEW_PASSWORD))
                .andExpect(status().isGone());
    }

    @Test
    void expiredInviteIs410() throws Exception {
        String token = invite(uniqueAdminEmail());
        clock.advance(Duration.ofHours(73));
        client().get(TOKENS + token).andExpect(status().isGone()).andExpect(jsonPath("$.detail").value(EXPIRED));
        client().post(START, Map.of("token", token, "fullName", "Meera Iyer", "password", NEW_PASSWORD))
                .andExpect(status().isGone());
    }

    @Test
    void unknownTokenIs404() throws Exception {
        client().get(TOKENS + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").andExpect(status().isNotFound());
    }

    @Test
    void reissueRevokesTheOldLink() throws Exception {
        String email = uniqueAdminEmail();
        String first = invite(email);
        String second = invite(email);
        client().get(TOKENS + first).andExpect(status().isGone());
        client().get(TOKENS + second).andExpect(status().isOk());
    }

    @Test
    void weakPasswordRefused() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        client().post(START, Map.of("token", token, "fullName", "Meera Iyer", "password", "short"))
                .andExpect(status().isBadRequest());
        client().post(START, Map.of("token", token, "fullName", "Meera Iyer", "password", "Password12345"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("this password has appeared in a data breach — choose another"));
        assertThat(jdbc.sql("select count(*) from users where email = :e").param("e", email).query(Long.class).single()).isZero();
        client().get(TOKENS + token).andExpect(status().isOk());
    }

    @Test
    void inviteForExistingEmailIs409() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/signup", Map.of("email", email, "password", "summer-in-goa-2026", "fullName", "Riya Sharma"))
                .andExpect(status().isCreated());
        String token = invite(email);
        client().post(START, Map.of("token", token, "fullName", "Riya Sharma", "password", NEW_PASSWORD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("this email already has a Dazé account — invite a different address"));
        assertThat(jdbc.sql("select role from users where email = :e").param("e", email).query(String.class).single())
                .isEqualTo("CUSTOMER");
    }

    @Test
    void wrongCodeKeepsTokenUsable() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        TestClient c = client();
        String secret = start(c, token, NEW_PASSWORD);
        c.post(FINISH, Map.of("token", token, "code", wrongCode(secret))).andExpect(status().isUnauthorized());
        assertThat(jdbc.sql("select count(*) from users where email = :e").param("e", email).query(Long.class).single()).isZero();
        assertThat(finish(c, token, currentCode(secret))).hasSize(10);
    }

    @Test
    void finishNeedsTheSessionThatStarted() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        TestClient c = client();
        String secret = start(c, token, NEW_PASSWORD);
        client().post(FINISH, Map.of("token", token, "code", currentCode(secret))).andExpect(status().isUnauthorized());
        // a session that started a different invite can't use it to claim this one, even with a code that is right
        // for its own secret
        String otherToken = invite(uniqueAdminEmail());
        TestClient other = client();
        String otherSecret = start(other, otherToken, NEW_PASSWORD);
        other.post(FINISH, Map.of("token", token, "code", currentCode(otherSecret))).andExpect(status().isUnauthorized());
        assertThat(finish(c, token, currentCode(secret))).hasSize(10);
    }

    @Test
    void enrolTokenNeedsCurrentPassword() throws Exception {
        String email = uniqueAdminEmail();
        createAdmin(email, ADMIN_PASSWORD);
        UUID id = adminId(email);
        jdbc.sql("update users set mfa_enabled = false, totp_secret_enc = null, totp_last_step = null where id = :id")
                .param("id", id).update();
        String token = tokens.issue(AdminTokenService.ENROL, email, id, null);

        TestClient c = client();
        c.get(TOKENS + token).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("ENROL"));
        c.post(START, Map.of("token", token, "password", "not-the-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("invalid email or password"));
        // finishing without a started enrolment does nothing
        c.post(FINISH, Map.of("token", token, "code", "123456")).andExpect(status().isUnauthorized());

        String secret = start(c, token, ADMIN_PASSWORD);
        // nothing is written before the code is verified
        assertThat(jdbc.sql("select totp_secret_enc is null from users where id = :id").param("id", id)
                .query(Boolean.class).single()).isTrue();
        finish(c, token, currentCode(secret));
        c.get("/api/admin/me").andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        assertThat(jdbc.sql("select count(*) from audit_log where action = :a and entity_id = :sid")
                .param("a", AuditService.Actions.ADMIN_2FA_ENROLLED).param("sid", id.toString())
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void secretNeverStoredBeforeCodeVerified() throws Exception {
        String email = uniqueAdminEmail();
        String token = invite(email);
        TestClient c = client();
        String secret = start(c, token, NEW_PASSWORD);
        assertThat(jdbc.sql("select count(*) from users where email = :e").param("e", email).query(Long.class).single()).isZero();
        // the session store holds the enrolment sealed, never the plain secret
        List<byte[]> attributes = jdbc.sql("select attribute_bytes from spring_session_attributes").query(byte[].class).list();
        for (byte[] bytes : attributes) {
            assertThat(new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(secret);
        }
    }
}
