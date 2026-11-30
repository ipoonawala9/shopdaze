package com.daze.shipping;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Delhivery credentials from env vars. Blank token = not connected yet (flat fees, no shipments). */
@ConfigurationProperties("daze.delhivery")
public record DelhiveryProperties(@DefaultValue("https://staging-express.delhivery.com") String baseUrl,
        @DefaultValue("") String token, @DefaultValue("") String webhookToken) {

    public boolean configured() {
        return token != null && !token.isBlank();
    }
}
