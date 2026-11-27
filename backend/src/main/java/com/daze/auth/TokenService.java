package com.daze.auth;

import com.daze.common.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One-time email-link tokens. Only the SHA-256 of a token is stored; the raw value lives only in the email. */
@Service
public class TokenService {

    private static final String INVALID = "this link is invalid or has expired";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final Clock clock;

    public TokenService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public String issue(UUID userId, AuthTokenType type, Duration ttl) {
        Instant now = clock.instant();
        jdbc.sql("update auth_tokens set used_at = :now where user_id = :user and type = :type and used_at is null")
                .param("now", Timestamp.from(now)).param("user", userId).param("type", type.name()).update();
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("insert into auth_tokens (user_id, type, token_hash, expires_at, created_at) values (:user, :type, :hash, :exp, :now)")
                .param("user", userId).param("type", type.name()).param("hash", sha256(raw))
                .param("exp", Timestamp.from(now.plus(ttl))).param("now", Timestamp.from(now)).update();
        return raw;
    }

    /** Atomically marks the token used and returns its user, or fails with the same message for every bad case. */
    @Transactional
    public UUID consume(String raw, AuthTokenType type) {
        if (raw == null || raw.isBlank() || raw.length() > 100) {
            throw new BadRequestException(INVALID);
        }
        Timestamp now = Timestamp.from(clock.instant());
        return jdbc.sql("""
                        update auth_tokens set used_at = :now
                        where token_hash = :hash and type = :type and used_at is null and expires_at > :now
                        returning user_id""")
                .param("now", now).param("hash", sha256(raw)).param("type", type.name())
                .query(UUID.class).optional()
                .orElseThrow(() -> new BadRequestException(INVALID));
    }

    static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
