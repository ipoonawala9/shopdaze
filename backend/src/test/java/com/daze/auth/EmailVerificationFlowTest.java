package com.daze.auth;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.email.LoggingEmailSender;
import com.daze.support.Emails;
import com.daze.support.TestClient;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class EmailVerificationFlowTest extends ApiTestSupport {

    @Autowired LoggingEmailSender emails;

    @Test
    void signupSendsVerificationAndTokenVerifies() throws Exception {
        TestClient c = client();
        String email = uniqueEmail();
        c.post("/api/auth/signup", Map.of("email", email, "password", "summer-in-goa-2026", "fullName", "Disha"))
                .andExpect(status().isCreated());
        c.get("/api/account/me").andExpect(jsonPath("$.emailVerified").value(false));

        String token = Emails.tokenFrom(Emails.latestTo(emails, email).orElseThrow());
        client().post("/api/auth/verify-email", Map.of("token", token)).andExpect(status().isNoContent());

        c.get("/api/account/me").andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void resendRequiresLoginAndIsLimited() throws Exception {
        client().post("/api/auth/resend-verification", null).andExpect(status().isUnauthorized());
        TestClient c = client();
        c.post("/api/auth/signup", Map.of("email", uniqueEmail(), "password", "summer-in-goa-2026", "fullName", "D"))
                .andExpect(status().isCreated());
        for (int i = 0; i < 3; i++) {
            c.post("/api/auth/resend-verification", null).andExpect(status().isAccepted());
        }
        c.post("/api/auth/resend-verification", null).andExpect(status().isTooManyRequests());
    }
}
