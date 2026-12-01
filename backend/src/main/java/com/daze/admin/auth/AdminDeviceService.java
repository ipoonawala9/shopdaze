package com.daze.admin.auth;

import com.daze.config.DazeProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Remembers the browsers each admin signs in from: a random {@code DAZE_ADMIN_DEVICE} cookie, stored only as its
 * SHA-256. A sign-in from a browser the admin hasn't used before can email them an alert.
 */
@Service
public class AdminDeviceService {

    public static final String COOKIE = "DAZE_ADMIN_DEVICE";
    static final Duration MAX_AGE = Duration.ofDays(400);
    private static final Pattern VALUE = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final int USER_AGENT_MAX = 300;
    private static final int SUMMARY_MAX = 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AdminEmails emails;
    private final DazeProperties props;
    private final Clock clock;

    AdminDeviceService(JdbcClient jdbc, TransactionTemplate tx, AdminEmails emails, DazeProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.emails = emails;
        this.props = props;
        this.clock = clock;
    }

    /** Registers or refreshes this browser for the admin; an unknown one with {@code alert} emails them after commit. */
    public void check(UUID userId, HttpServletRequest request, HttpServletResponse response, boolean alert) {
        String presented = presented(request);
        String value = presented == null ? newValue() : presented;
        String hash = sha256(value);
        String userAgent = userAgent(request);
        Timestamp now = Timestamp.from(clock.instant());
        Boolean known = tx.execute(status -> {
            int updated = jdbc.sql("""
                            update admin_devices set last_seen_at = :now, user_agent = :ua
                            where user_id = :user and device_hash = :hash""")
                    .param("now", now).param("ua", userAgent).param("user", userId).param("hash", hash)
                    .update();
            if (updated > 0) {
                return true;
            }
            int inserted = jdbc.sql("""
                            insert into admin_devices (user_id, device_hash, user_agent, first_seen_at, last_seen_at)
                            values (:user, :hash, :ua, :now, :now)
                            on conflict (user_id, device_hash) do nothing""")
                    .param("user", userId).param("hash", hash).param("ua", userAgent).param("now", now)
                    .update();
            return inserted == 0; // a parallel sign-in from the same browser registered it first
        });
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(props.cookies().secure())
                .sameSite("Strict")
                .path("/api/admin")
                .maxAge(MAX_AGE)
                .build()
                .toString());
        if (!Boolean.TRUE.equals(known) && alert) {
            emails.securityAlert(userId, "new sign-in from " + summary(userAgent));
        }
    }

    private static String presented(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (COOKIE.equals(c.getName()) && c.getValue() != null && VALUE.matcher(c.getValue()).matches()) {
                return c.getValue();
            }
        }
        return null;
    }

    private static String newValue() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String userAgent(HttpServletRequest request) {
        String ua = request.getHeader(HttpHeaders.USER_AGENT);
        if (ua == null) {
            return null;
        }
        String clean = ua.replaceAll("\\p{Cntrl}", "").strip();
        return clean.isEmpty() ? null : clean.substring(0, Math.min(clean.length(), USER_AGENT_MAX));
    }

    private static String summary(String userAgent) {
        if (userAgent == null) {
            return "an unknown browser";
        }
        return userAgent.substring(0, Math.min(userAgent.length(), SUMMARY_MAX));
    }
}
