package com.daze.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

import com.daze.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class SecurityBaselineTest extends ApiTestSupport {

    @Test
    void requestWithoutProxySecretIsRejected() throws Exception {
        mvc.perform(get("/api/csrf")).andExpect(status().isForbidden());
        mvc.perform(get("/api/csrf").header("X-Daze-Proxy-Secret", "wrong"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void healthAndWebhooksBypassProxySecret() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk());
    }

    @Test
    void unauthenticatedAccountAccessIs401Json() throws Exception {
        mvc.perform(get("/api/account/me").with(proxied()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void postWithoutCsrfIs403() throws Exception {
        mvc.perform(post("/api/auth/login").with(proxied(freshIp()))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void csrfEndpointIssuesCookie() throws Exception {
        mvc.perform(get("/api/csrf").with(proxied()))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", containsString("XSRF-TOKEN=")));
    }

    @Test
    void securityHeadersPresent() throws Exception {
        mvc.perform(get("/api/csrf").with(proxied()))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));
        mvc.perform(get("/api/account/me").with(proxied()))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void clientIpTrustedOnlyWithSecret() throws Exception {
        mvc.perform(get("/api/test-echo/ip").with(proxied("1.2.3.4")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ip").value("1.2.3.4"));
        mvc.perform(get("/api/test-echo/ip").header("X-Daze-Client-IP", "1.2.3.4"))
                .andExpect(status().isForbidden());
    }
}
