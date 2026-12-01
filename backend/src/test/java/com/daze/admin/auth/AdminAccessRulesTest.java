package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every way of reaching {@code /api/admin/**} without a full, fresh admin sign-in is refused. */
class AdminAccessRulesTest extends AdminTestSupport {

    private static final String ME = "/api/admin/me";

    String email;
    String secret;

    @BeforeEach
    void admin() {
        clock.reset();
        email = uniqueAdminEmail();
        secret = createAdmin(email, ADMIN_PASSWORD);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void anonymousIs401() throws Exception {
        client().get(ME).andExpect(status().isUnauthorized());
    }

    @Test
    void customerSessionIs403() throws Exception {
        signedIn().get(ME).andExpect(status().isForbidden());
    }

    @Test
    void pendingSessionIs403() throws Exception {
        TestClient c = client();
        c.post("/api/admin/auth/login", Map.of("email", email, "password", ADMIN_PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.next").value("VERIFY"));
        c.get(ME).andExpect(status().isForbidden());
    }

    @Test
    void fullSignInIs200() throws Exception {
        signInAdmin(email, ADMIN_PASSWORD, secret).get(ME)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.fullName").value("Disha Jain"))
                .andExpect(jsonPath("$.recoveryCodesLeft").value(0));
    }

    @Test
    void withoutProxySecretIs403() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        mvc.perform(get(ME).cookie(new Cookie("DAZE_SESSION", c.sessionValue())))
                .andExpect(status().isForbidden());
    }

    @Test
    void withoutCsrfIs403() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        mvc.perform(post("/api/admin/auth/logout").with(proxied(c.ip())).cookie(new Cookie("DAZE_SESSION", c.sessionValue())))
                .andExpect(status().isForbidden());
        c.get(ME).andExpect(status().isOk());
    }

    @Test
    void absoluteLifetimeIs8Hours() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        clock.advance(Duration.ofHours(7).plusMinutes(59));
        c.get(ME).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(2));
        c.get(ME).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("your admin session has ended — sign in again"));
        clock.reset();
        c.get(ME).andExpect(status().isUnauthorized());
    }

    @Test
    void idleTimeoutIs30Minutes() throws Exception {
        TestClient c = client();
        c.post("/api/admin/auth/login", Map.of("email", email, "password", ADMIN_PASSWORD)).andExpect(status().isOk());
        assertThat(maxInactiveInterval(c)).isEqualTo(300);
        c.post("/api/admin/auth/verify", Map.of("code", nextCode(email, secret))).andExpect(status().isOk());
        assertThat(maxInactiveInterval(c)).isEqualTo(1800);
    }

    @Test
    void responsesAreNoindexNoStore() throws Exception {
        signInAdmin(email, ADMIN_PASSWORD, secret).get(ME)
                .andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Cache-Control", "no-store"));
        client().get(ME)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Cache-Control", "no-store"));
        client().post("/api/admin/auth/login", Map.of("email", email, "password", "not-the-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void adminSessionCannotUseCustomerRoutes() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        c.get("/api/account/addresses").andExpect(status().isForbidden());
        c.get("/api/account/me").andExpect(status().isForbidden());
        c.post("/api/auth/resend-verification", null).andExpect(status().isForbidden());

        TestClient pending = client();
        pending.post("/api/admin/auth/login", Map.of("email", email, "password", ADMIN_PASSWORD)).andExpect(status().isOk());
        pending.get("/api/account/me").andExpect(status().isForbidden());

        client().get("/api/account/me").andExpect(status().isUnauthorized());
        signedIn().get("/api/account/me").andExpect(status().isOk());
    }

    @Test
    void absoluteLifetimeHoldsOnPercentEncodedPaths() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        Cookie session = new Cookie("DAZE_SESSION", c.sessionValue());
        mvc.perform(get(URI.create("/api/%61dmin/me")).with(proxied(c.ip())).cookie(session))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Cache-Control", "no-store"));
        clock.advance(Duration.ofHours(8).plusMinutes(1));
        mvc.perform(get(URI.create("/api/%61dmin/me")).with(proxied(c.ip())).cookie(session))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Cache-Control", "no-store"));
        clock.reset();
        c.get(ME).andExpect(status().isUnauthorized());
    }

    @Test
    void expiredAdminSessionEndsOnAnyPath() throws Exception {
        TestClient c = signInAdmin(email, ADMIN_PASSWORD, secret);
        clock.advance(Duration.ofHours(8).plusMinutes(1));
        c.get("/api/csrf").andExpect(status().isNoContent());
        clock.reset();
        c.get(ME).andExpect(status().isUnauthorized());
    }

    private int maxInactiveInterval(TestClient c) {
        return jdbc.sql("select max_inactive_interval from spring_session where session_id = :id")
                .param("id", sessionId(c)).query(Integer.class).single();
    }
}
