package com.daze.storefront;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

/**
 * POSTs the tag to the storefront's internal revalidate route, on a virtual thread so an admin save never waits on it.
 * A failure is only logged: the storefront's own cache expires within minutes anyway.
 */
public class HttpStorefrontRevalidator implements StorefrontRevalidator {

    private static final Logger log = LoggerFactory.getLogger(HttpStorefrontRevalidator.class);

    private final RestClient client;
    private final String secret;

    public HttpStorefrontRevalidator(RestClient client, String secret) {
        this.client = client;
        this.secret = secret;
    }

    @Override
    public void revalidate(String tag) {
        Thread.ofVirtual().name("storefront-revalidate").start(() -> {
            try {
                client.post().uri("/internal/revalidate")
                        .header("X-Daze-Proxy-Secret", secret)
                        .body(Map.of("tag", tag))
                        .retrieve().toBodilessEntity();
            } catch (RuntimeException e) {
                log.warn("storefront revalidate of '{}' failed: {}", tag, e.getClass().getSimpleName());
            }
        });
    }
}
