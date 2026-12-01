package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService;
import com.daze.email.LoggingEmailSender;
import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

class AdminAuthApiTest extends AdminTestSupport {

    private static final String LOGIN = "/api/admin/auth/login";
    private static final String VERIFY = "/api/admin/auth/verify";
    private static final String ALERT_SUBJECT = "security alert";

    @Autowired LoggingEmailSender emails;
    @Autowired com.daze.admin.AdminProperties adminProps;

    String email;
    String secret;

    @BeforeEach
    void admin() {
        clock.reset();
        if (!adminProps.configured()) {
            return; // the nested unconfigured context injects this instance too; there's no key to seal a secret with
        }
        email = uniqueAdminEmail();
        secret = createAdmin(email, ADMIN_PASSWORD);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static Map<String, String> creds(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    @Test
    void wrongPasswordAndUnknownEmailSameMessage() throws Exception {
        String wrong = client().post(LOGIN, creds(email, "not-the-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("invalid email or password"))
                .andReturn().getResponse().getContentAsString();
        String unknown = client().post(LOGIN, creds(uniqueAdminEmail(), "not-the-password"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(wrong).isEqualTo(unknown);
    }

    @Test
    void customerCredentialsOnAdminLoginAre401() throws Exception {
        String customer = uniqueEmail();
        client().post("/api/auth/signup", Map.of("email", customer, "password", "summer-in-goa-2026", "fullName", "Riya Sharma"))
                .andExpect(status().isCreated());
        TestClient c = client();
        c.post(LOGIN, creds(customer, "summer-in-goa-2026"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("invalid email or password"));
        c.get("/api/account/me").andExpect(status().isUnauthorized());
    }

    @Test
    void adminCredentialsOnCustomerLoginAre401() throws Exception {
        client().post("/api/auth/login", creds(email, ADMIN_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("invalid email or password"));
        client().post("/api/auth/login", creds(email, "not-the-password")).andExpect(status().isUnauthorized());
        assertThat(failedLogins()).isZero();
    }

    @Test
    void sessionIdRotatesAtLoginAndAtVerify() throws Exception {
        TestClient c = client();
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        String first = c.sessionValue();
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        String second = c.sessionValue();
        c.post(VERIFY, Map.of("code", nextCode(email, secret))).andExpect(status().isOk());
        String third = c.sessionValue();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull().isNotEqualTo(first);
        assertThat(third).isNotNull().isNotEqualTo(second);
    }

    @Test
    void totpCodeCannotBeReused() throws Exception {
        TestClient c = client();
        String code = nextCode(email, secret);
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        c.post(VERIFY, Map.of("code", code)).andExpect(status().isOk());
        c.post("/api/admin/auth/logout", null).andExpect(status().isNoContent());
        c.get("/api/admin/me").andExpect(status().isUnauthorized());
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        c.post(VERIFY, Map.of("code", code))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("that code didn't work"));
    }

    @Test
    void fifthWrongCodeEndsPendingSession() throws Exception {
        TestClient c = client();
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) {
            c.post(VERIFY, Map.of("code", wrongCode(secret))).andExpect(status().isUnauthorized());
        }
        assertThat(failedLogins()).isZero();
        c.post(VERIFY, Map.of("code", "not-a-recovery-code")).andExpect(status().isUnauthorized());
        c.post(VERIFY, Map.of("code", nextCode(email, secret))).andExpect(status().isUnauthorized());
        assertThat(failedLogins()).isEqualTo(1);
    }

    @Test
    void lockoutDoublesEachTime() throws Exception {
        for (int i = 0; i < 5; i++) {
            client().post(LOGIN, creds(email, "wrong-password-" + i)).andExpect(status().isUnauthorized());
        }
        assertThat(lockedUntil()).isCloseTo(clock.instant().plus(Duration.ofMinutes(15)), within(1, ChronoUnit.MINUTES));
        clock.advance(Duration.ofMinutes(4)); // the per-account limit refills one attempt; the lock still holds
        client().post(LOGIN, creds(email, ADMIN_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("invalid email or password"));
        assertThat(jdbc.sql("select count(*) from audit_log where action = :a and entity_id = :id and after->>'until' is not null")
                .param("a", AuditService.Actions.ADMIN_LOCKED).param("id", adminId(email).toString())
                .query(Long.class).single()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(16));
        for (int i = 0; i < 5; i++) {
            client().post(LOGIN, creds(email, "wrong-password-" + i)).andExpect(status().isUnauthorized());
        }
        assertThat(lockedUntil()).isCloseTo(clock.instant().plus(Duration.ofMinutes(30)), within(1, ChronoUnit.MINUTES));
    }

    @Test
    void perAccountLimitAcrossIps() throws Exception {
        for (int i = 0; i < 5; i++) {
            client().post(LOGIN, creds(email, "wrong-password-" + i)).andExpect(status().isUnauthorized());
        }
        client().post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isTooManyRequests());
    }

    @Test
    void recoveryCodeWorksOnceAndAlerts() throws Exception {
        List<String> codes = giveRecoveryCodes(email);
        long alertsBefore = emails.count(email, ALERT_SUBJECT);
        TestClient c = client();
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        c.post(VERIFY, Map.of("code", codes.get(0).toUpperCase())).andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodesLeft").value(9));
        assertThat(emails.count(email, ALERT_SUBJECT)).isEqualTo(alertsBefore + 1);
        assertThat(emails.latestTo(email).orElseThrow().text()).contains("a recovery code was used to sign in");

        TestClient other = client();
        other.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        other.post(VERIFY, Map.of("code", codes.get(0))).andExpect(status().isUnauthorized());
    }

    @Test
    void newDeviceAlertsKnownDeviceDoesNot() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        assertThat(emails.count(email, ALERT_SUBJECT)).isEqualTo(1);
        assertThat(emails.latestTo(email).orElseThrow().text()).contains("new sign-in from");
        String device = c.cookie("DAZE_ADMIN_DEVICE");
        assertThat(device).matches("[A-Za-z0-9_-]{43}");
        assertThat(jdbc.sql("select device_hash from admin_devices where user_id = :id").param("id", adminId(email))
                .query(String.class).single()).hasSize(64).isNotEqualTo(device);

        c.post("/api/admin/auth/logout", null).andExpect(status().isNoContent());
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        c.post(VERIFY, Map.of("code", nextCode(email, secret))).andExpect(status().isOk());
        assertThat(emails.count(email, ALERT_SUBJECT)).isEqualTo(1);

        signInAdmin(email, ADMIN_PASSWORD, secret);
        assertThat(emails.count(email, ALERT_SUBJECT)).isEqualTo(2);
    }

    @Test
    void deviceCookieIsHardened() throws Exception {
        TestClient c = client();
        c.post(LOGIN, creds(email, ADMIN_PASSWORD)).andExpect(status().isOk());
        List<String> setCookies = c.post(VERIFY, Map.of("code", nextCode(email, secret))).andExpect(status().isOk())
                .andReturn().getResponse().getHeaders("Set-Cookie");
        String device = setCookies.stream().filter(h -> h.startsWith("DAZE_ADMIN_DEVICE=")).findFirst().orElseThrow();
        assertThat(device).contains("HttpOnly").contains("Secure").contains("SameSite=Strict").contains("Path=/api/admin")
                .contains("Max-Age=" + Duration.ofDays(400).toSeconds());
    }

    @Test
    void enrolRequiredAfterCorrectPassword() throws Exception {
        jdbc.sql("update users set mfa_enabled = false, totp_secret_enc = null where email = :e").param("e", email).update();
        TestClient c = client();
        c.post(LOGIN, creds(email, ADMIN_PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENROL_REQUIRED"))
                .andExpect(jsonPath("$.detail").value("finish setting up 2-step verification from the link in your email"));
        c.post(VERIFY, Map.of("code", "123456")).andExpect(status().isUnauthorized());
        client().post(LOGIN, creds(email, "not-the-password")).andExpect(status().isUnauthorized());
    }

    @Test
    void signInIsAudited() throws Exception {
        UUID id = adminId(email);
        signInAdmin(email, ADMIN_PASSWORD, secret);
        assertThat(jdbc.sql("""
                        select count(*) from audit_log
                        where action = :a and admin_user_id = :id and entity = 'user' and entity_id = :sid""")
                .param("a", AuditService.Actions.ADMIN_SIGNED_IN).param("id", id).param("sid", id.toString())
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void successClearsFailuresAndLockLevel() throws Exception {
        client().post(LOGIN, creds(email, "not-the-password")).andExpect(status().isUnauthorized());
        jdbc.sql("update users set lock_level = 2 where email = :e").param("e", email).update();
        assertThat(failedLogins()).isEqualTo(1);
        signInAdmin(email, ADMIN_PASSWORD, secret);
        assertThat(failedLogins()).isZero();
        assertThat(jdbc.sql("select lock_level from users where email = :e").param("e", email).query(Integer.class).single()).isZero();
    }

    @Test
    void verifyWithoutPendingSessionIs401() throws Exception {
        client().post(VERIFY, Map.of("code", nextCode(email, secret))).andExpect(status().isUnauthorized());
        signedIn().post(VERIFY, Map.of("code", nextCode(email, secret))).andExpect(status().isUnauthorized());
    }

    private int failedLogins() {
        return jdbc.sql("select failed_login_count from users where email = :e").param("e", email).query(Integer.class).single();
    }

    private Instant lockedUntil() {
        return jdbc.sql("select locked_until from users where email = :e").param("e", email)
                .query((rs, i) -> rs.getTimestamp(1).toInstant()).single();
    }

    @Nested
    @TestPropertySource(properties = "daze.admin.totp-key=")
    class Unconfigured {

        @Test
        void unconfiguredIs503() throws Exception {
            assertThat(adminProps.configured()).isFalse();
            client().post(LOGIN, creds("someone@example.com", "whatever-password"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.detail").value("admin sign-in isn't set up"));
        }
    }
}
