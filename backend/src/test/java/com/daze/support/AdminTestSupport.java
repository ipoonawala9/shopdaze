package com.daze.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.admin.auth.RecoveryCodes;
import com.daze.admin.auth.SecretBox;
import com.daze.admin.auth.Totp;
import com.daze.support.TestBeans.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Admin accounts and signed-in admin clients for admin API tests. */
public abstract class AdminTestSupport extends ApiTestSupport {

    public static final String ADMIN_PASSWORD = "monsoon-in-pune-2026";

    @Autowired protected PasswordEncoder encoder;
    @Autowired protected SecretBox secretBox;
    @Autowired protected MutableClock clock;

    /** Inserts an active, MFA-enabled admin and returns its Base32 TOTP secret. */
    protected String createAdmin(String email, String password) {
        UUID id = UUID.randomUUID();
        String secret = Totp.newSecret();
        jdbc.sql("""
                        insert into users (id, email, password_hash, full_name, role, status, email_verified_at, mfa_enabled, totp_secret_enc)
                        values (:id, :email, :hash, 'Disha Jain', 'ADMIN', 'ACTIVE', now(), true, :enc)""")
                .param("id", id)
                .param("email", email)
                .param("hash", encoder.encode(password))
                .param("enc", secretBox.seal(secret.getBytes(StandardCharsets.US_ASCII), id))
                .update();
        return secret;
    }

    /** Stores 10 fresh recovery codes for the admin and returns them in plain text. */
    protected List<String> giveRecoveryCodes(String email) {
        UUID id = adminId(email);
        List<String> codes = RecoveryCodes.generate();
        for (String code : codes) {
            jdbc.sql("insert into admin_recovery_codes (user_id, code_hash) values (:id, :h)")
                    .param("id", id).param("h", RecoveryCodes.hash(code)).update();
        }
        return codes;
    }

    protected UUID adminId(String email) {
        return jdbc.sql("select id from users where email = :e").param("e", email).query(UUID.class).single();
    }

    /** Password then TOTP at the next unused step: a fully signed-in admin client. */
    protected TestClient signInAdmin(String email, String password, String secret) throws Exception {
        TestClient c = client();
        c.post("/api/admin/auth/login", Map.of("email", email, "password", password)).andExpect(status().isOk());
        c.post("/api/admin/auth/verify", Map.of("code", nextCode(email, secret))).andExpect(status().isOk());
        return c;
    }

    /**
     * A code the server will accept now: the oldest step in the ±1 window that is newer than the last one used. When
     * the whole window is used up, the test clock moves forward one step.
     */
    protected String nextCode(String email, String secret) {
        Long last = jdbc.sql("select totp_last_step from users where email = :e").param("e", email)
                .query((rs, i) -> (Long) rs.getObject(1)).list().getFirst();
        long current = Totp.step(clock.instant());
        long step = last == null ? current - 1 : Math.max(current - 1, last + 1);
        if (step > current + 1) {
            clock.advance(Duration.ofSeconds(30));
            return nextCode(email, secret);
        }
        return Totp.code(secret, step);
    }

    /** A six-digit code that matches no step in the current window. */
    protected String wrongCode(String secret) {
        long current = Totp.step(clock.instant());
        for (int n = 0; ; n++) {
            String candidate = String.format(java.util.Locale.ROOT, "%06d", (123456 + n * 7919) % 1_000_000);
            boolean matches = false;
            for (long s = current - 1; s <= current + 1; s++) {
                matches |= Totp.code(secret, s).equals(candidate);
            }
            if (!matches) {
                return candidate;
            }
        }
    }

    /** Confirms the password for sensitive actions (step-up, valid 5 minutes). */
    protected void stepUp(TestClient client, String password) throws Exception {
        client.post("/api/admin/auth/step-up", Map.of("password", password)).andExpect(status().isNoContent());
    }

    protected static String uniqueAdminEmail() {
        return "admin-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    /** The Spring Session id behind a client's DAZE_SESSION cookie (the cookie value is base64). */
    protected static String sessionId(TestClient c) {
        return new String(Base64.getDecoder().decode(c.sessionValue()), StandardCharsets.UTF_8);
    }
}
