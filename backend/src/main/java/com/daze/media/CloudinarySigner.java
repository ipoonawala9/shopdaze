package com.daze.media;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * Cloudinary's request signature: the parameters sorted by name and joined as {@code k=v&k=v}, the API secret appended,
 * then SHA-1 as lowercase hex. Empty values are left out. Never logs the secret or any signature.
 */
@Component
public class CloudinarySigner {

    private final CloudinaryProperties props;

    public CloudinarySigner(CloudinaryProperties props) {
        this.props = props;
    }

    public String sign(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        new TreeMap<>(params).forEach((k, v) -> {
            if (v != null && !v.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append('&');
                }
                sb.append(k).append('=').append(v);
            }
        });
        sb.append(props.apiSecret());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is unavailable", e);
        }
    }

    /** Constant-time comparison of a claimed signature against the one these parameters should carry. */
    public boolean matches(Map<String, String> params, String claimed) {
        if (claimed == null || !props.configured()) {
            return false;
        }
        byte[] expected = sign(params).getBytes(StandardCharsets.US_ASCII);
        byte[] given = claimed.strip().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, given);
    }
}
