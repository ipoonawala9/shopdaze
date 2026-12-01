package com.daze.admin.auth;

import com.daze.admin.auth.AdminTokenService.Token;
import com.daze.admin.auth.dto.EnrolFinish;
import com.daze.admin.auth.dto.EnrolStart;
import com.daze.admin.auth.dto.TokenInfo;
import com.daze.audit.AuditService;
import com.daze.auth.AuthService;
import com.daze.auth.PasswordPolicy;
import com.daze.common.ConflictException;
import com.daze.common.GoneException;
import com.daze.common.UnauthorizedException;
import com.daze.security.AuthenticatedUser;
import com.daze.user.Role;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.Serial;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Accepting an invite, or setting up 2-step verification again after a reset, from an emailed link.
 * <ul>
 *   <li>{@code start} checks the link and the inputs and makes a new authenticator secret. The secret (sealed) and the
 *       checked inputs (a password hash, never the password) wait in the HTTP session; nothing is written to the
 *       account.</li>
 *   <li>{@code finish} checks a code against that secret, then in one transaction claims the link, creates or updates
 *       the admin, stores 10 recovery-code hashes and audits it, and signs the browser in.</li>
 * </ul>
 * An {@code ENROL} link alone is useless: {@code start} needs the account's current password, and {@code finish} only
 * works in the session that passed {@code start} for that same link.
 */
@Service
public class EnrolmentService {

    static final String EMAIL_TAKEN = "this email already has a Dazé account — invite a different address";
    private static final String INVALID = "invalid email or password";
    private static final String START_AGAIN = "start again from the link in your email";
    private static final String WRONG_CODE = "that code didn't work";

    private final AdminTokenService tokens;
    private final AdminAuthService auth;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder encoder;
    private final SecretBox secretBox;
    private final AdminDeviceService devices;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    EnrolmentService(AdminTokenService tokens, AdminAuthService auth, PasswordPolicy passwordPolicy, PasswordEncoder encoder,
            SecretBox secretBox, AdminDeviceService devices, AuditService audit, JdbcClient jdbc, TransactionTemplate tx,
            Clock clock) {
        this.tokens = tokens;
        this.auth = auth;
        this.passwordPolicy = passwordPolicy;
        this.encoder = encoder;
        this.secretBox = secretBox;
        this.devices = devices;
        this.audit = audit;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    /**
     * What waits in the session between start and finish. {@code userId} is the new admin's id for an invite (chosen
     * now, so the secret can be sealed to it) or the existing admin's for a re-enrolment.
     */
    record PendingEnrol(UUID tokenId, String type, String email, UUID userId, String fullName, String passwordHash,
            byte[] sealedSecret) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
    }

    public TokenInfo inspect(String raw) {
        auth.requireConfigured();
        return tokens.inspect(raw);
    }

    public EnrolStart start(String rawToken, String fullName, String password, HttpServletRequest request) {
        auth.requireConfigured();
        Token token = tokens.live(rawToken);
        String secret = Totp.newSecret();
        PendingEnrol pending;
        if (AdminTokenService.INVITE.equals(token.type())) {
            if (emailTaken(token.email())) {
                throw new ConflictException(EMAIL_TAKEN);
            }
            String name = AuthService.cleanName(fullName);
            passwordPolicy.validate(password); // the breach check is an HTTP call: no transaction is open
            String hash = encoder.encode(password);
            UUID newId = UUID.randomUUID();
            pending = new PendingEnrol(token.id(), token.type(), token.email(), newId, name, hash, seal(secret, newId));
        } else {
            if (token.userId() == null || !auth.checkPassword(token.userId(), password, true)) {
                throw new UnauthorizedException(INVALID);
            }
            pending = new PendingEnrol(token.id(), token.type(), token.email(), token.userId(), null, null,
                    seal(secret, token.userId()));
        }
        request.getSession(true).setAttribute(AdminSession.ENROL, pending);
        return new EnrolStart(secret, Totp.otpauthUri(token.email(), secret));
    }

    public EnrolFinish finish(String rawToken, String rawCode, HttpServletRequest request, HttpServletResponse response) {
        auth.requireConfigured();
        Token token = tokens.live(rawToken);
        HttpSession session = request.getSession(false);
        PendingEnrol pending = session != null && session.getAttribute(AdminSession.ENROL) instanceof PendingEnrol p ? p : null;
        if (pending == null || !pending.tokenId().equals(token.id()) || !pending.type().equals(token.type())
                || (AdminTokenService.ENROL.equals(token.type()) && !pending.userId().equals(token.userId()))) {
            throw new UnauthorizedException(START_AGAIN);
        }
        Instant now = clock.instant();
        String secret = new String(secretBox.open(pending.sealedSecret(), pending.userId()), StandardCharsets.US_ASCII);
        OptionalLong step = Totp.verify(secret, rawCode.strip().replace(" ", ""), now, null);
        if (step.isEmpty()) {
            throw new UnauthorizedException(WRONG_CODE); // the link and the started enrolment stay usable
        }
        List<String> codes = RecoveryCodes.generate();
        UUID userId = pending.userId();
        try {
            tx.executeWithoutResult(status -> {
                tokens.claim(token.id());
                if (AdminTokenService.INVITE.equals(pending.type())) {
                    insertAdmin(pending, step.getAsLong(), now);
                    audit.record(userId, AuditService.Actions.ADMIN_INVITE_ACCEPTED, "user", userId.toString(), null,
                            Map.of("email", pending.email()));
                } else {
                    updateEnrolment(pending, step.getAsLong());
                    audit.record(userId, AuditService.Actions.ADMIN_2FA_ENROLLED, "user", userId.toString(), null, null);
                }
                for (String code : codes) {
                    jdbc.sql("insert into admin_recovery_codes (user_id, code_hash) values (:id, :h)")
                            .param("id", userId).param("h", RecoveryCodes.hash(code)).update();
                }
            });
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException(EMAIL_TAKEN); // a customer signed up with this email after start
        }
        AdminSession.startVerified(new AuthenticatedUser(userId, pending.email(), Role.ADMIN), now, request, response);
        devices.check(userId, request, response, false);
        return new EnrolFinish(codes);
    }

    private void insertAdmin(PendingEnrol p, long step, Instant now) {
        jdbc.sql("""
                        insert into users (id, email, password_hash, full_name, role, status, email_verified_at, mfa_enabled,
                                           totp_secret_enc, totp_last_step, created_at)
                        values (:id, :email, :hash, :name, 'ADMIN', 'ACTIVE', :now, true, :enc, :step, :now)""")
                .param("id", p.userId()).param("email", p.email()).param("hash", p.passwordHash()).param("name", p.fullName())
                .param("now", Timestamp.from(now)).param("enc", p.sealedSecret()).param("step", step)
                .update();
    }

    private void updateEnrolment(PendingEnrol p, long step) {
        int updated = jdbc.sql("""
                        update users set totp_secret_enc = :enc, mfa_enabled = true, totp_last_step = :step
                        where id = :id and role = 'ADMIN' and status = 'ACTIVE' and deleted_at is null""")
                .param("enc", p.sealedSecret()).param("step", step).param("id", p.userId())
                .update();
        if (updated != 1) {
            throw new GoneException(AdminTokenService.EXPIRED); // removed since the link was sent; rolls back the claim
        }
        jdbc.sql("delete from admin_recovery_codes where user_id = :id").param("id", p.userId()).update();
    }

    private boolean emailTaken(String email) {
        return jdbc.sql("select exists (select 1 from users where email = :e)").param("e", email).query(Boolean.class).single();
    }

    private byte[] seal(String secret, UUID userId) {
        return secretBox.seal(secret.getBytes(StandardCharsets.US_ASCII), userId);
    }
}
