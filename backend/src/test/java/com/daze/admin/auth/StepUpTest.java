package com.daze.admin.auth;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StepUpTest extends AdminTestSupport {

    private static final String STEP_UP = "/api/admin/auth/step-up";
    /** A step-up-gated route: regenerating recovery codes. */
    private static final String GATED = "/api/admin/me/recovery-codes";

    String email;
    String secret;
    TestClient c;

    @BeforeEach
    void admin() throws Exception {
        clock.reset();
        email = uniqueAdminEmail();
        secret = createAdmin(email, ADMIN_PASSWORD);
        c = signInAdmin(email, ADMIN_PASSWORD, secret);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void missingStepUpIs403WithCode() throws Exception {
        c.post(GATED, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"))
                .andExpect(jsonPath("$.detail").value("confirm it's you to continue"));
    }

    @Test
    void passwordStepUpWorks() throws Exception {
        c.post(STEP_UP, Map.of("password", "not-the-password")).andExpect(status().isUnauthorized());
        c.post(GATED, null).andExpect(status().isForbidden());
        stepUp(c, ADMIN_PASSWORD);
        c.post(GATED, null).andExpect(status().isOk()).andExpect(jsonPath("$.recoveryCodes.length()").value(10));
    }

    @Test
    void codeStepUpWorks() throws Exception {
        String code = nextCode(email, secret);
        c.post(STEP_UP, Map.of("code", code)).andExpect(status().isNoContent());
        c.post(GATED, null).andExpect(status().isOk());
        // the same code is never accepted twice
        TestClient other = signInAdmin(email, ADMIN_PASSWORD, secret);
        other.post(STEP_UP, Map.of("code", code)).andExpect(status().isUnauthorized());
        other.post(STEP_UP, Map.of("code", wrongCode(secret))).andExpect(status().isUnauthorized());
        other.post(GATED, null).andExpect(status().isForbidden());
    }

    @Test
    void stepUpExpiresAfter5Minutes() throws Exception {
        stepUp(c, ADMIN_PASSWORD);
        clock.advance(Duration.ofMinutes(4).plusSeconds(59));
        c.post(GATED, null).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(1));
        c.post(GATED, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
    }

    @Test
    void exactlyOneOfPasswordOrCode() throws Exception {
        c.post(STEP_UP, Map.of()).andExpect(status().isBadRequest());
        c.post(STEP_UP, Map.of("password", ADMIN_PASSWORD, "code", nextCode(email, secret))).andExpect(status().isBadRequest());
    }

    @Test
    void needsAVerifiedSession() throws Exception {
        client().post(STEP_UP, Map.of("password", ADMIN_PASSWORD)).andExpect(status().isUnauthorized());
        TestClient pending = client();
        pending.post("/api/admin/auth/login", Map.of("email", email, "password", ADMIN_PASSWORD)).andExpect(status().isOk());
        pending.post(STEP_UP, Map.of("password", ADMIN_PASSWORD)).andExpect(status().isUnauthorized());
        signedIn().post(STEP_UP, Map.of("password", "summer-in-goa-2026")).andExpect(status().isUnauthorized());
    }

    @Test
    void fiveWrongEndTheSession() throws Exception {
        for (int i = 0; i < 4; i++) {
            c.post(STEP_UP, Map.of("password", "wrong-password-" + i)).andExpect(status().isUnauthorized());
        }
        c.get("/api/admin/me").andExpect(status().isOk());
        c.post(STEP_UP, Map.of("code", wrongCode(secret))).andExpect(status().isUnauthorized());
        c.get("/api/admin/me").andExpect(status().isUnauthorized());
    }

    @Test
    void freshSignInNeedsAFreshStepUp() throws Exception {
        stepUp(c, ADMIN_PASSWORD);
        c.post("/api/admin/auth/logout", null).andExpect(status().isNoContent());
        c.post("/api/admin/auth/login", Map.of("email", email, "password", ADMIN_PASSWORD)).andExpect(status().isOk());
        c.post("/api/admin/auth/verify", Map.of("code", nextCode(email, secret))).andExpect(status().isOk());
        c.post(GATED, null).andExpect(status().isForbidden());
    }
}
