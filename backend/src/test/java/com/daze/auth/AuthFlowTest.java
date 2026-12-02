package com.daze.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.TestBeans.CountingPasswordEncoder;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AuthFlowTest extends ApiTestSupport {

    static final String GOOD_PASSWORD = "summer-in-goa-2026";

    @Autowired MutableClock clock;
    @Autowired CountingPasswordEncoder encoder;
    @Autowired com.daze.support.TestBeans.FakePwnedChecker pwned;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private Map<String, String> signupBody(String email) {
        return Map.of("email", email, "password", GOOD_PASSWORD, "fullName", "Disha Jain");
    }

    @Test
    void signupCreatesArgon2UserAndLogsIn() throws Exception {
        TestClient c = client();
        String email = uniqueEmail();
        c.post("/api/auth/signup", signupBody(email))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.emailVerified").value(false));
        c.get("/api/account/me").andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Disha Jain"));
        String hash = jdbc.sql("select password_hash from users where email = ?").param(email).query(String.class).single();
        assertThat(hash).startsWith("$argon2id$");
    }

    @Test
    void sessionCookieIsHardened() throws Exception {
        String setCookie = client().post("/api/auth/signup", signupBody(uniqueEmail()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).startsWith("DAZE_SESSION=").contains("HttpOnly").contains("SameSite=Lax").contains("Path=/").contains("Secure");
    }

    @Test
    void duplicateSignupIs409() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/signup", signupBody(email)).andExpect(status().isCreated());
        client().post("/api/auth/signup", signupBody(email)).andExpect(status().isConflict());
    }

    @Test
    void loginWithWrongPasswordAndUnknownEmailLookIdentical() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/signup", signupBody(email)).andExpect(status().isCreated());
        String wrongPassword = client().post("/api/auth/login", Map.of("email", email, "password", "not-the-password"))
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        String unknownEmail = client().post("/api/auth/login", Map.of("email", uniqueEmail(), "password", "not-the-password"))
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        assertThat(wrongPassword).isEqualTo(unknownEmail);
    }

    @Test
    void fiveFailuresLockAccount() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/signup", signupBody(email)).andExpect(status().isCreated());
        TestClient c = client();
        for (int i = 0; i < 5; i++) {
            c.post("/api/auth/login", Map.of("email", email, "password", "wrong-password-" + i))
                    .andExpect(status().isUnauthorized());
        }
        c.post("/api/auth/login", Map.of("email", email, "password", GOOD_PASSWORD)).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofMinutes(16));
        c.post("/api/auth/login", Map.of("email", email, "password", GOOD_PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void loginRotatesSessionId() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/signup", signupBody(email)).andExpect(status().isCreated());
        TestClient c = client();
        c.post("/api/auth/login", Map.of("email", email, "password", GOOD_PASSWORD)).andExpect(status().isOk());
        String first = c.sessionValue();
        c.post("/api/auth/login", Map.of("email", email, "password", GOOD_PASSWORD)).andExpect(status().isOk());
        assertThat(first).isNotNull();
        assertThat(c.sessionValue()).isNotNull().isNotEqualTo(first);
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        TestClient c = client();
        c.post("/api/auth/signup", signupBody(uniqueEmail())).andExpect(status().isCreated());
        c.post("/api/auth/logout", null).andExpect(status().isNoContent());
        c.get("/api/account/me").andExpect(status().isUnauthorized());
    }

    @Test
    void meNeverLeaksSecrets() throws Exception {
        TestClient c = client();
        c.post("/api/auth/signup", signupBody(uniqueEmail())).andExpect(status().isCreated());
        String body = c.get("/api/account/me").andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("password", "Hash", "totp", "failed", "locked");
    }

    @Test
    void emailIsNormalisedEverywhere() throws Exception {
        String local = "disha-" + java.util.UUID.randomUUID().toString().substring(0, 6);
        client().post("/api/auth/signup", signupBody("  " + local.toUpperCase() + "@Gmail.COM "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(local + "@gmail.com"));
        client().post("/api/auth/login", Map.of("email", local + "@gmail.com", "password", GOOD_PASSWORD))
                .andExpect(status().isOk());
        client().post("/api/auth/signup", signupBody(local.toUpperCase() + "@gmail.com"))
                .andExpect(status().isConflict());
    }

    @Test
    void hugePasswordRejectedBeforeHashing() throws Exception {
        String huge = "x".repeat(10_000);
        int before = encoder.calls.get();
        client().post("/api/auth/signup", Map.of("email", uniqueEmail(), "password", huge, "fullName", "A"))
                .andExpect(status().isBadRequest());
        client().post("/api/auth/login", Map.of("email", uniqueEmail(), "password", huge))
                .andExpect(status().isBadRequest());
        assertThat(encoder.calls.get()).isEqualTo(before);
    }

    @Test
    void shortOrPwnedPasswordRejected() throws Exception {
        client().post("/api/auth/signup", Map.of("email", uniqueEmail(), "password", "short", "fullName", "A"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("password must be 10–128 characters"));
        client().post("/api/auth/signup", Map.of("email", uniqueEmail(), "password", "Password12345", "fullName", "A"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("this password has appeared in a data breach — choose another"));
    }

    @Test
    void nulBytesInEmailNeverError() throws Exception {
        client().post("/api/auth/login", Map.of("email", "a\u0000@x.com", "password", "whatever-123"))
                .andExpect(status().is4xxClientError());
        client().post("/api/auth/forgot-password", Map.of("email", "b\u0000@x.com")).andExpect(status().is(org.hamcrest.Matchers.lessThan(500)));
        client().post("/api/newsletter", Map.of("email", "c\u0000@x.com")).andExpect(status().is(org.hamcrest.Matchers.lessThan(500)));
    }

    @Test
    void slowWorkRunsOutsideTransactions() throws Exception {
        pwned.callsInTransaction.set(0);
        encoder.callsInTransaction.set(0);
        String email = uniqueEmail();
        client().post("/api/auth/signup", signupBody(email)).andExpect(status().isCreated());
        client().post("/api/auth/login", Map.of("email", email, "password", GOOD_PASSWORD)).andExpect(status().isOk());
        client().post("/api/auth/login", Map.of("email", email, "password", "wrong-password-x")).andExpect(status().isUnauthorized());
        assertThat(pwned.calls.get()).isPositive();
        assertThat(pwned.callsInTransaction.get()).as("breach checks inside a DB transaction").isZero();
        assertThat(encoder.callsInTransaction.get()).as("argon2 work inside a DB transaction").isZero();
    }

    @Test
    void loginIsRateLimited() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 10; i++) {
            c.post("/api/auth/login", Map.of("email", uniqueEmail(), "password", "whatever-123"))
                    .andExpect(status().isUnauthorized());
        }
        c.post("/api/auth/login", Map.of("email", uniqueEmail(), "password", "whatever-123"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void signupStoresPhone() throws Exception {
        TestClient c = client();
        Map<String, String> body = new java.util.HashMap<>(signupBody(uniqueEmail()));
        body.put("phone", "+971 50 123 4567");
        c.post("/api/auth/signup", body).andExpect(status().isCreated()).andExpect(jsonPath("$.phone").value("+971501234567"));
    }

    @Test
    void signupWithoutPhoneStillWorks() throws Exception {
        client().post("/api/auth/signup", signupBody(uniqueEmail())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").doesNotExist());
    }

    @Test
    void badPhoneIs400AndMakesNoAccount() throws Exception {
        String email = uniqueEmail();
        Map<String, String> body = new java.util.HashMap<>(signupBody(email));
        body.put("phone", "12345");
        client().post("/api/auth/signup", body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("enter a valid mobile number with its country code"));
        assertThat(jdbc.sql("select count(*) from users where email = :e").param("e", email).query(Long.class).single()).isZero();
    }
}
