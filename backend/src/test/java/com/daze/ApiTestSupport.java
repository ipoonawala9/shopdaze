package com.daze;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Shared base for API integration tests: one Spring context, one Postgres container. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestEchoController.class})
public abstract class ApiTestSupport {

    public static final String PROXY_SECRET = "test-proxy-secret-0123456789abcdef0123456789";
    public static final String DEFAULT_IP = "203.0.113.10";

    @Autowired
    protected MockMvc mvc;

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
