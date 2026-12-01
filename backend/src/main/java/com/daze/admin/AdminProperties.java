package com.daze.admin;

import java.util.Base64;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Admin console settings under {@code daze.admin.*}. A blank path or key leaves the console off; a non-blank key that
 * isn't base64 of exactly 32 bytes stops startup.
 */
@ConfigurationProperties("daze.admin")
public record AdminProperties(@DefaultValue("") String path, @DefaultValue("") String totpKey,
        @DefaultValue("") String ipAllowlist, @DefaultValue("") String bootstrapEmail) {

    private static final Pattern PATH = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    public AdminProperties {
        path = path == null ? "" : path.strip();
        totpKey = totpKey == null ? "" : totpKey.strip();
        ipAllowlist = ipAllowlist == null ? "" : ipAllowlist.strip();
        bootstrapEmail = bootstrapEmail == null ? "" : bootstrapEmail.strip();
        if (!totpKey.isEmpty() && decodeKey(totpKey) == null) {
            throw new IllegalStateException("ADMIN_TOTP_KEY must be base64 of exactly 32 bytes");
        }
    }

    /** True when the path is valid and the key is usable: the console is on. */
    public boolean configured() {
        return PATH.matcher(path).matches() && decodeKey(totpKey) != null;
    }

    /** The decoded 32-byte key, or null when blank or invalid. */
    public byte[] keyBytes() {
        return decodeKey(totpKey);
    }

    private static byte[] decodeKey(String key) {
        if (key.isEmpty()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(key);
            return bytes.length == 32 ? bytes : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Never prints the key (or the bootstrap address, which is personal data). */
    @Override
    public String toString() {
        return "AdminProperties[path=" + path + ", totpKey=" + (totpKey.isEmpty() ? "[blank]" : "[redacted]")
                + ", ipAllowlist=" + ipAllowlist + ", bootstrapEmail=" + (bootstrapEmail.isEmpty() ? "[blank]" : "[set]") + "]";
    }
}
