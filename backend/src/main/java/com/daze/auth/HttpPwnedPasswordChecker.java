package com.daze.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

/**
 * Have I Been Pwned range API (k-anonymity): only the first 5 hex chars of the SHA-1 leave the
 * server. Fails open, so an outage never blocks signups.
 */
public class HttpPwnedPasswordChecker implements PwnedPasswordChecker {

    private static final Logger log = LoggerFactory.getLogger(HttpPwnedPasswordChecker.class);
    private final RestClient client;

    public HttpPwnedPasswordChecker(RestClient.Builder builder) {
        this.client = builder.baseUrl("https://api.pwnedpasswords.com").build();
    }

    @Override
    public boolean isPwned(String rawPassword) {
        String sha1 = sha1Hex(rawPassword);
        String prefix = sha1.substring(0, 5);
        String suffix = sha1.substring(5);
        try {
            String body = client.get().uri("/range/{prefix}", prefix)
                    .header("Add-Padding", "true")
                    .retrieve().body(String.class);
            if (body == null) {
                return false;
            }
            for (String line : body.split("\\r?\\n")) {
                int colon = line.indexOf(':');
                if (colon > 0 && line.substring(0, colon).equalsIgnoreCase(suffix)) {
                    return Long.parseLong(line.substring(colon + 1).trim()) > 0;
                }
            }
            return false;
        } catch (RuntimeException e) {
            log.warn("pwned-password check unavailable, allowing password: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    private static String sha1Hex(String s) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
