package com.daze.newsletter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.TestClient;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NewsletterApiTest extends ApiTestSupport {

    @Test
    void subscribeIsIdempotent202() throws Exception {
        String email = uniqueEmail();
        client().post("/api/newsletter", Map.of("email", email)).andExpect(status().isAccepted());
        client().post("/api/newsletter", Map.of("email", " " + email.toUpperCase())).andExpect(status().isAccepted());
        assertThat(jdbc.sql("select count(*) from newsletter_subscribers where email = ?").param(email).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void invalidEmail400() throws Exception {
        client().post("/api/newsletter", Map.of("email", "not-an-email")).andExpect(status().isBadRequest());
    }

    @Test
    void rateLimitedPerIp() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 5; i++) {
            c.post("/api/newsletter", Map.of("email", uniqueEmail())).andExpect(status().isAccepted());
        }
        c.post("/api/newsletter", Map.of("email", uniqueEmail())).andExpect(status().isTooManyRequests());
    }
}
