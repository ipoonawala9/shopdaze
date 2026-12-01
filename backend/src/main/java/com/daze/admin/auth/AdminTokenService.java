package com.daze.admin.auth;

import com.daze.admin.auth.dto.TokenInfo;
import com.daze.common.GoneException;
import com.daze.common.NotFoundException;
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
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Admin email-link tokens: {@code INVITE} (a new admin) and {@code ENROL} (set up 2-step verification again after a
 * reset). The raw token exists only in the email; the table keeps its SHA-256. A token works once, for 72 hours, and
 * issuing a new one for the same type and email revokes the old one.
 */
@Service
public class AdminTokenService {

    public static final String INVITE = "INVITE";
    public static final String ENROL = "ENROL";
    public static final Duration TTL = Duration.ofHours(72);
    static final String EXPIRED = "this link has expired — ask for a new one";
    private static final String UNKNOWN = "this link isn't valid";
    private static final Pattern RAW = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    AdminTokenService(JdbcClient jdbc, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    /** A freshly issued token: its row id and the raw value for the email link. */
    public record Issued(UUID id, String raw) {}

    /** A live token as stored (never the raw value). */
    record Token(UUID id, String type, String email, UUID userId, String hash) {}

    /** Issues a token and returns the raw value. Joins the caller's transaction when there is one. */
    public String issue(String type, String email, UUID userId, UUID invitedBy) {
        return create(type, email, userId, invitedBy).raw();
    }

    /**
     * Like {@link #issue} but also returns the row id (for the audit entry). Live tokens of the same type and email are
     * revoked first, under a per-email lock, so two parallel issues can't both stay live.
     */
    public Issued create(String type, String email, UUID userId, UUID invitedBy) {
        if (!INVITE.equals(type) && !ENROL.equals(type)) {
            throw new IllegalArgumentException("unknown admin token type");
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        UUID id = tx.execute(status -> {
            lock(type, email);
            jdbc.sql("""
                            update admin_tokens set revoked_at = :now
                            where type = :type and email = :email and used_at is null and revoked_at is null""")
                    .param("now", Timestamp.from(now)).param("type", type).param("email", email).update();
            return jdbc.sql("""
                            insert into admin_tokens (type, email, user_id, invited_by, token_hash, expires_at, created_at)
                            values (:type, :email, :user, :by, :hash, :exp, :now)
                            returning id""")
                    .param("type", type).param("email", email).param("user", userId).param("by", invitedBy)
                    .param("hash", sha256(raw)).param("exp", Timestamp.from(now.plus(TTL))).param("now", Timestamp.from(now))
                    .query(UUID.class).single();
        });
        return new Issued(id, raw);
    }

    /** Serialises issuing for one type and email until the surrounding transaction ends. */
    void lock(String type, String email) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:k, 0))").param("k", "admin-token:" + type + ":" + email)
                .query().singleRow();
    }

    /** True when a token of this type for this email is unused, unrevoked and unexpired. */
    boolean hasLive(String type, String email) {
        return jdbc.sql("""
                        select exists (select 1 from admin_tokens
                                       where type = :type and email = :email and used_at is null and revoked_at is null
                                         and expires_at > :now)""")
                .param("type", type).param("email", email).param("now", Timestamp.from(clock.instant()))
                .query(Boolean.class).single();
    }

    /** What a link is for. Unknown → 404; used, revoked or expired → 410. */
    public TokenInfo inspect(String raw) {
        Token t = live(raw);
        return new TokenInfo(t.type(), t.email());
    }

    /** The live token behind a raw value. Unknown → 404; used, revoked or expired → 410. */
    Token live(String raw) {
        if (raw == null || !RAW.matcher(raw).matches()) {
            throw new NotFoundException(UNKNOWN);
        }
        String hash = sha256(raw);
        record Row(Token token, boolean dead) {}
        Row row = jdbc.sql("""
                        select id, type, email, user_id,
                               (used_at is not null or revoked_at is not null or expires_at <= :now) as dead
                        from admin_tokens where token_hash = :hash""")
                .param("hash", hash).param("now", Timestamp.from(clock.instant()))
                .query((rs, i) -> new Row(new Token(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("email"),
                        rs.getObject("user_id", UUID.class), hash), rs.getBoolean("dead")))
                .optional()
                .orElseThrow(() -> new NotFoundException(UNKNOWN));
        if (row.dead()) {
            throw new GoneException(EXPIRED);
        }
        return row.token();
    }

    /**
     * Marks the token used, in the caller's transaction. Only one claim can win: a used, revoked or (by now) expired
     * token changes no row and gets 410.
     */
    void claim(UUID id) {
        Timestamp now = Timestamp.from(clock.instant());
        int claimed = jdbc.sql("""
                        update admin_tokens set used_at = :now
                        where id = :id and used_at is null and revoked_at is null and expires_at > :now""")
                .param("now", now).param("id", id).update();
        if (claimed != 1) {
            throw new GoneException(EXPIRED);
        }
    }

    /** Revokes a pending invite, in the caller's transaction. Returns its email, or null when it isn't pending. */
    public String revokeInvite(UUID id) {
        return jdbc.sql("""
                        update admin_tokens set revoked_at = :now
                        where id = :id and type = 'INVITE' and used_at is null and revoked_at is null
                        returning email""")
                .param("now", Timestamp.from(clock.instant())).param("id", id)
                .query(String.class).optional().orElse(null);
    }

    /** Revokes every unused token for a user (they were removed), in the caller's transaction. */
    public void revokeAllFor(UUID userId) {
        jdbc.sql("update admin_tokens set revoked_at = :now where user_id = :id and used_at is null and revoked_at is null")
                .param("now", Timestamp.from(clock.instant())).param("id", userId).update();
    }

    static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
