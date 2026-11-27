package com.daze.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import com.daze.support.Emails;
import com.daze.support.TestClient;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PasswordResetFlowTest extends ApiTestSupport {

    static final String OLD = "summer-in-goa-2026";
    static final String NEW = "monsoon-in-kerala-2027";
    static final String GENERIC = "if an account exists for that email, we've sent a reset link";

    @Autowired LoggingEmailSender emails;
    @Autowired com.daze.support.TestBeans.CountingPasswordEncoder encoder;
    @Autowired com.daze.support.TestBeans.FakePwnedChecker pwned;

    private String signup(TestClient c) throws Exception {
        String email = uniqueEmail();
        c.post("/api/auth/signup", Map.of("email", email, "password", OLD, "fullName", "Disha")).andExpect(status().isCreated());
        return email;
    }

    private String requestResetToken(String email) throws Exception {
        client().post("/api/auth/forgot-password", Map.of("email", email)).andExpect(status().isAccepted());
        EmailMessage m = Emails.latestTo(emails, email).filter(e -> e.subject().contains("reset")).orElseThrow();
        return Emails.tokenFrom(m);
    }

    @Test
    void unknownEmailGets202AndNoEmail() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/forgot-password", Map.of("email", email))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(GENERIC));
        assertThat(Emails.latestTo(emails, email)).isEmpty();
    }

    @Test
    void knownEmailGets202AndLink() throws Exception {
        String email = signup(client());
        client().post("/api/auth/forgot-password", Map.of("email", "  " + email.toUpperCase() + " "))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(GENERIC));
        EmailMessage m = Emails.latestTo(emails, email).orElseThrow();
        assertThat(m.html()).contains("http://localhost:3000/reset-password?token=");
    }

    @Test
    void resetChangesPasswordAndKillsOtherSessions() throws Exception {
        TestClient sessionA = client();
        String email = signup(sessionA);
        sessionA.get("/api/account/me").andExpect(status().isOk());

        String token = requestResetToken(email);
        client().post("/api/auth/reset-password", Map.of("token", token, "password", NEW)).andExpect(status().isNoContent());

        sessionA.get("/api/account/me").andExpect(status().isUnauthorized());
        client().post("/api/auth/login", Map.of("email", email, "password", NEW)).andExpect(status().isOk());
        client().post("/api/auth/login", Map.of("email", email, "password", OLD)).andExpect(status().isUnauthorized());
        assertThat(Emails.latestTo(emails, email).orElseThrow().subject()).contains("password was changed");
    }

    @Test
    void resetHashesOutsideTransactions() throws Exception {
        String token = requestResetToken(signup(client()));
        encoder.callsInTransaction.set(0);
        pwned.callsInTransaction.set(0);
        client().post("/api/auth/reset-password", Map.of("token", token, "password", NEW)).andExpect(status().isNoContent());
        assertThat(encoder.callsInTransaction.get()).isZero();
        assertThat(pwned.callsInTransaction.get()).isZero();
    }

    @Test
    void resetTokenReuseIs400() throws Exception {
        String token = requestResetToken(signup(client()));
        client().post("/api/auth/reset-password", Map.of("token", token, "password", NEW)).andExpect(status().isNoContent());
        client().post("/api/auth/reset-password", Map.of("token", token, "password", NEW + "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("this link is invalid or has expired"));
    }

    @Test
    void resetAppliesPasswordPolicy() throws Exception {
        String token = requestResetToken(signup(client()));
        client().post("/api/auth/reset-password", Map.of("token", token, "password", "short"))
                .andExpect(status().isBadRequest());
        client().post("/api/auth/reset-password", Map.of("token", token, "password", NEW))
                .andExpect(status().isNoContent());
    }

    @Test
    void forgotPasswordIsRateLimitedPerIp() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 5; i++) {
            c.post("/api/auth/forgot-password", Map.of("email", uniqueEmail())).andExpect(status().isAccepted());
        }
        c.post("/api/auth/forgot-password", Map.of("email", uniqueEmail())).andExpect(status().isTooManyRequests());
    }
}
