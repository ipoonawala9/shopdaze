package com.daze.admin.auth;

import com.daze.admin.AdminProperties;
import com.daze.admin.auth.dto.AdminMe;
import com.daze.admin.auth.dto.LoginStep;
import com.daze.audit.AuditService;
import com.daze.common.ApiException;
import com.daze.common.BadRequestException;
import com.daze.common.TooManyRequestsException;
import com.daze.common.UnauthorizedException;
import com.daze.security.AuthenticatedUser;
import com.daze.security.RateLimitPolicy;
import com.daze.security.RateLimiter;
import com.daze.user.Role;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Admin sign-in: password, then a TOTP or recovery code. Every refusal of the password step looks the same (message and
 * hashing work) whatever the reason. Wrong passwords on an admin, and the fifth wrong code on a pending session, count
 * towards a lockout that doubles each time (15 min, 30 min, … capped at 24 h). No database transaction is open while
 * a password is hashed.
 */
@Service
public class AdminAuthService {

    static final int MAX_FAILURES = 5;
    static final int MAX_CODE_FAILURES = 5;
    static final RateLimitPolicy ACCOUNT_LIMIT = new RateLimitPolicy("admin-login-account", 5, Duration.ofMinutes(15));
    private static final String INVALID = "invalid email or password";
    private static final String WRONG_CODE = "that code didn't work";
    private static final String SIGN_IN_AGAIN = "please sign in again";
    private static final String STEP_UP_WRONG = "that didn't match — try again";
    private static final String STEP_UP_ONE_OF = "enter your password or a code from your authenticator app";
    private static final Pattern SIX_DIGITS = Pattern.compile("^[0-9]{6}$");

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final PasswordEncoder encoder;
    private final RateLimiter limiter;
    private final AdminProperties props;
    private final SecretBox secretBox;
    private final AuditService audit;
    private final AdminDeviceService devices;
    private final AdminEmails emails;
    private final Clock clock;
    private volatile String dummyHash;

    AdminAuthService(JdbcClient jdbc, TransactionTemplate tx, PasswordEncoder encoder, RateLimiter limiter,
            AdminProperties props, SecretBox secretBox, AuditService audit, AdminDeviceService devices, AdminEmails emails,
            Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.encoder = encoder;
        this.limiter = limiter;
        this.props = props;
        this.secretBox = secretBox;
        this.audit = audit;
        this.devices = devices;
        this.emails = emails;
        this.clock = clock;
    }

    /** 503 when the console isn't configured. */
    static final class AdminSignInUnavailableException extends ApiException {
        AdminSignInUnavailableException() {
            super(HttpStatus.SERVICE_UNAVAILABLE, "admin sign-in isn't set up");
        }
    }

    /** 403: the password is right but 2-step verification was never finished (or was reset). */
    static final class EnrolRequiredException extends ApiException {
        EnrolRequiredException() {
            super(HttpStatus.FORBIDDEN, "finish setting up 2-step verification from the link in your email",
                    Map.of("code", "ENROL_REQUIRED"));
        }
    }

    private record AdminRow(UUID id, String email, String fullName, String passwordHash, String role, String status,
            Instant deletedAt, Instant lockedUntil, boolean mfaEnabled, byte[] totpSecretEnc, Long totpLastStep) {

        /** An active, undeleted, unlocked admin account. */
        boolean canSignIn(Instant now) {
            return Role.ADMIN.name().equals(role) && "ACTIVE".equals(status) && deletedAt == null
                    && (lockedUntil == null || !lockedUntil.isAfter(now));
        }

        boolean enrolled() {
            return mfaEnabled && totpSecretEnc != null;
        }
    }

    /** Step 1: the password. Success leaves a pending session that can only submit a code. */
    public LoginStep login(String email, String password, HttpServletRequest request, HttpServletResponse response) {
        if (!props.configured()) {
            throw new AdminSignInUnavailableException();
        }
        if (!limiter.consume("admin-login:" + email, ACCOUNT_LIMIT).allowed()) {
            throw new TooManyRequestsException();
        }
        AdminRow user = find("email", email).orElse(null);
        boolean realHash = user != null && user.passwordHash() != null && user.passwordHash().startsWith("$");
        // always one hash, so unknown, customer, disabled and locked accounts take as long as a real check
        boolean matches = encoder.matches(password, realHash ? user.passwordHash() : dummyHash()) && realHash;
        if (user == null || !user.canSignIn(clock.instant())) {
            throw new UnauthorizedException(INVALID);
        }
        if (!matches) {
            recordFailure(user.id());
            throw new UnauthorizedException(INVALID);
        }
        if (!user.enrolled()) {
            throw new EnrolRequiredException();
        }
        AdminSession.startPending(principal(user), request, response);
        return LoginStep.VERIFY;
    }

    /** Step 2: a TOTP or recovery code on a pending session. Success makes the session a verified admin session. */
    public AdminMe verify(String rawCode, HttpServletRequest request, HttpServletResponse response) {
        UUID id = AdminSession.pendingUser(request);
        if (id == null) {
            throw new UnauthorizedException(SIGN_IN_AGAIN);
        }
        Instant now = clock.instant();
        AdminRow user = find("id", id).orElse(null);
        if (user == null || !user.canSignIn(now) || !user.enrolled()) {
            AdminSession.end(request);
            throw new UnauthorizedException(SIGN_IN_AGAIN);
        }
        String code = rawCode.strip().replace(" ", "");
        boolean recovery = !SIX_DIGITS.matcher(code).matches();
        boolean accepted = recovery ? claimRecoveryCode(id, code) : claimTotpStep(user, code, now);
        if (!accepted) {
            if (AdminSession.recordVerifyFailure(request) >= MAX_CODE_FAILURES) {
                AdminSession.end(request);
                recordFailure(id);
            }
            throw new UnauthorizedException(WRONG_CODE);
        }
        jdbc.sql("update users set failed_login_count = 0, lock_level = 0, locked_until = null where id = :id")
                .param("id", id).update();
        // audited before the session gains any power: a sign-in that can't be recorded doesn't happen
        audit.recordNow(id, recovery ? AuditService.Actions.ADMIN_SIGNED_IN_RECOVERY : AuditService.Actions.ADMIN_SIGNED_IN,
                "user", id.toString(), null, null);
        AdminSession.startVerified(principal(user), now, request, response);
        // a recovery-code sign-in always alerts, so the device check doesn't send a second email
        devices.check(id, request, response, !recovery);
        if (recovery) {
            emails.securityAlert(id, "a recovery code was used to sign in");
        }
        return me(id);
    }

    /**
     * Step-up on a verified session: the password or a 6-digit authenticator code (exactly one). A code follows the
     * sign-in replay rule. The fifth wrong answer on a session ends it and counts as one failed sign-in.
     */
    public void stepUp(String password, String code, HttpServletRequest request) {
        AuthenticatedUser me = AdminSession.verifiedUser(request);
        if (me == null) {
            throw new UnauthorizedException(SIGN_IN_AGAIN);
        }
        boolean hasPassword = password != null && !password.isEmpty();
        boolean hasCode = code != null && !code.isBlank();
        if (hasPassword == hasCode) {
            throw new BadRequestException(STEP_UP_ONE_OF);
        }
        boolean ok = hasPassword ? checkPassword(me.id(), password, false) : claimTotp(me.id(), code);
        if (!ok) {
            if (AdminSession.recordStepUpFailure(request) >= MAX_CODE_FAILURES) {
                AdminSession.end(request);
                recordFailure(me.id());
            }
            throw new UnauthorizedException(STEP_UP_WRONG);
        }
        AdminSession.markSteppedUp(request.getSession(false), clock.instant());
    }

    public void logout(HttpServletRequest request) {
        AdminSession.end(request);
    }

    public AdminMe me(UUID id) {
        return jdbc.sql("""
                        select u.id, u.email, u.full_name,
                               (select count(*) from admin_recovery_codes c where c.user_id = u.id and c.used_at is null) as left_codes
                        from users u where u.id = :id""")
                .param("id", id)
                .query((rs, i) -> new AdminMe(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("full_name"),
                        rs.getInt("left_codes")))
                .single();
    }

    /** 503 unless the console is configured (valid path and key). */
    void requireConfigured() {
        if (!props.configured()) {
            throw new AdminSignInUnavailableException();
        }
    }

    /**
     * Checks a password for an admin who can sign in, with exactly one hash whatever the account's state. With
     * {@code countFailure}, a wrong password on such an admin counts towards the lockout, as at login.
     */
    boolean checkPassword(UUID id, String password, boolean countFailure) {
        AdminRow user = find("id", id).orElse(null);
        boolean realHash = user != null && user.passwordHash() != null && user.passwordHash().startsWith("$");
        boolean matches = encoder.matches(password, realHash ? user.passwordHash() : dummyHash()) && realHash;
        if (user == null || !user.canSignIn(clock.instant())) {
            return false;
        }
        if (!matches && countFailure) {
            recordFailure(id);
        }
        return matches;
    }

    /** A 6-digit authenticator code for an enrolled admin who can sign in, under the sign-in replay rule. */
    boolean claimTotp(UUID id, String rawCode) {
        Instant now = clock.instant();
        AdminRow user = find("id", id).orElse(null);
        if (user == null || !user.canSignIn(now) || !user.enrolled()) {
            return false;
        }
        String code = rawCode.strip().replace(" ", "");
        return SIX_DIGITS.matcher(code).matches() && claimTotpStep(user, code, now);
    }

    /** The code must match a step newer than the last one used, and claiming that step must win any race. */
    private boolean claimTotpStep(AdminRow user, String code, Instant now) {
        String secret = new String(secretBox.open(user.totpSecretEnc(), user.id()), StandardCharsets.US_ASCII);
        OptionalLong step = Totp.verify(secret, code, now, user.totpLastStep());
        if (step.isEmpty()) {
            return false;
        }
        return jdbc.sql("""
                        update users set totp_last_step = :s
                        where id = :id and (totp_last_step is null or totp_last_step < :s)""")
                .param("s", step.getAsLong()).param("id", user.id())
                .update() == 1;
    }

    private boolean claimRecoveryCode(UUID id, String code) {
        return jdbc.sql("""
                        update admin_recovery_codes set used_at = now()
                        where user_id = :id and code_hash = :h and used_at is null""")
                .param("id", id).param("h", RecoveryCodes.hash(code))
                .update() == 1;
    }

    /**
     * One failed sign-in. The fifth in a row locks the account for 15 min × 2^lock_level (at most 24 h) and raises the
     * level; a full sign-in resets it. One statement, so parallel guesses can't each read the same count.
     */
    void recordFailure(UUID id) {
        Optional<Instant> lockedUntil = tx.execute(status -> jdbc.sql("""
                        update users set
                          locked_until = case when failed_login_count + 1 >= :max
                                              then cast(:now as timestamptz)
                                                   + least(900 * power(2, least(lock_level, 10)), 86400) * interval '1 second'
                                              else locked_until end,
                          lock_level = case when failed_login_count + 1 >= :max then lock_level + 1 else lock_level end,
                          failed_login_count = case when failed_login_count + 1 >= :max then 0 else failed_login_count + 1 end
                        where id = :id
                        returning failed_login_count, locked_until""")
                .param("max", MAX_FAILURES)
                .param("now", Timestamp.from(clock.instant()))
                .param("id", id)
                .query((rs, i) -> rs.getInt("failed_login_count") == 0 ? rs.getTimestamp("locked_until").toInstant() : null)
                .optional());
        if (lockedUntil != null && lockedUntil.isPresent()) {
            audit.recordNow(null, AuditService.Actions.ADMIN_LOCKED, "user", id.toString(), null,
                    Map.of("until", lockedUntil.get().toString()));
        }
    }

    private static final String SELECT_ROW = """
            select id, email, full_name, password_hash, role, status, deleted_at, locked_until, mfa_enabled,
                   totp_secret_enc, totp_last_step
            from users""";

    private Optional<AdminRow> find(String column, Object value) {
        String where = column.equals("id") ? " where id = :v" : " where email = :v";
        return jdbc.sql(SELECT_ROW + where)
                .param("v", value)
                .query(AdminAuthService::row)
                .optional();
    }

    private static AdminRow row(ResultSet rs, int i) throws SQLException {
        Timestamp deleted = rs.getTimestamp("deleted_at");
        Timestamp locked = rs.getTimestamp("locked_until");
        long last = rs.getLong("totp_last_step");
        Long lastStep = rs.wasNull() ? null : last;
        return new AdminRow(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("full_name"),
                rs.getString("password_hash"), rs.getString("role"), rs.getString("status"),
                deleted == null ? null : deleted.toInstant(), locked == null ? null : locked.toInstant(),
                rs.getBoolean("mfa_enabled"), rs.getBytes("totp_secret_enc"), lastStep);
    }

    private static AuthenticatedUser principal(AdminRow user) {
        return new AuthenticatedUser(user.id(), user.email(), Role.ADMIN);
    }

    private String dummyHash() {
        String h = dummyHash;
        if (h == null) {
            h = encoder.encode("dummy-password-for-timing");
            dummyHash = h;
        }
        return h;
    }
}
