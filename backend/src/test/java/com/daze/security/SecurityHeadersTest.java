package com.daze.security;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import com.daze.ApiTestSupport;
import com.daze.support.TestClient;
import java.util.List;
import org.junit.jupiter.api.Test;

class SecurityHeadersTest extends ApiTestSupport {

    @Test
    void apiResponsesCarryStrictHeaders() throws Exception {
        TestClient c = client();
        for (String path : List.of("/api/health", "/api/no-such-route")) {
            c.get(path)
                    .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                    .andExpect(header().string("Strict-Transport-Security", containsString("max-age=63072000")))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"));
        }
    }
}
