package com.daze;

import com.daze.support.TestBeans;
import com.daze.support.TestClient;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Shared base for API integration tests: one Spring context, one Postgres container. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestEchoController.class, TestBeans.class})
public abstract class ApiTestSupport {

    public static final String PROXY_SECRET = "test-proxy-secret-0123456789abcdef0123456789";
    public static final String DEFAULT_IP = "203.0.113.10";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper json;

    @Autowired
    protected JdbcClient jdbc;

    /** A fresh browser-like client with its own IP and cookie jar. */
    protected TestClient client() {
        return new TestClient(mvc, json, freshIp());
    }

    /** A client signed in as a brand-new customer. */
    protected TestClient signedIn() throws Exception {
        TestClient c = client();
        c.post("/api/auth/signup", java.util.Map.of("email", uniqueEmail(), "password", "summer-in-goa-2026", "fullName", "Riya Sharma"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated());
        return c;
    }

    /** A signed-in customer whose email is already confirmed (can check out). */
    protected TestClient verified() throws Exception {
        TestClient c = signedIn();
        String body = c.get("/api/account/me").andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("id").asString();
        jdbc.sql("update users set email_verified_at = now() where id = ?::uuid").param(id).update();
        return c;
    }

    protected static String uniqueEmail() {
        return "user-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    /** Marks the request as coming through the Next.js proxy with the given client IP. */
    protected static RequestPostProcessor proxied(String clientIp) {
        return request -> {
            request.addHeader("X-Daze-Proxy-Secret", PROXY_SECRET);
            request.addHeader("X-Daze-Client-IP", clientIp);
            return request;
        };
    }

    protected static RequestPostProcessor proxied() {
        return proxied(DEFAULT_IP);
    }

    /** A random documentation-range IP so rate limits from one test don't leak into another. */
    protected static String freshIp() {
        int n = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, 65_000);
        return "198.51." + (n / 255) + "." + (n % 255);
    }
}
