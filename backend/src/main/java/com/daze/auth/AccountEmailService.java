package com.daze.auth;

import com.daze.config.DazeProperties;
import com.daze.email.EmailSender;
import com.daze.email.EmailTemplates;
import com.daze.common.TooManyRequestsException;
import com.daze.security.RateLimitPolicy;
import com.daze.security.RateLimiter;
import com.daze.security.SessionInvalidator;
import com.daze.user.User;
import com.daze.user.UserRepository;
import com.daze.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

/** Email verification and forgotten-password flows. */
@Service
public class AccountEmailService {

    static final Duration VERIFY_TTL = Duration.ofHours(24);
    static final Duration RESET_TTL = Duration.ofMinutes(30);
    private static final RateLimitPolicy RESEND = new RateLimitPolicy("resend-verification", 3, Duration.ofHours(1));
    private static final RateLimitPolicy FORGOT_PER_EMAIL = new RateLimitPolicy("forgot-email", 3, Duration.ofHours(1));

    private final UserRepository users;
    private final TokenService tokens;
    private final EmailSender email;
    private final EmailTemplates templates;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder encoder;
    private final SessionInvalidator sessions;
    private final RateLimiter limiter;
    private final DazeProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final JdbcClient jdbc;

    public AccountEmailService(UserRepository users, TokenService tokens, EmailSender email, EmailTemplates templates,
            PasswordPolicy passwordPolicy, PasswordEncoder encoder, SessionInvalidator sessions, RateLimiter limiter,
            DazeProperties props, Clock clock, TransactionTemplate tx, JdbcClient jdbc) {
        this.users = users;
        this.tokens = tokens;
        this.email = email;
        this.templates = templates;
        this.passwordPolicy = passwordPolicy;
        this.encoder = encoder;
        this.sessions = sessions;
        this.limiter = limiter;
        this.props = props;
        this.clock = clock;
        this.tx = tx;
        this.jdbc = jdbc;
    }

    @EventListener
    public void onSignup(UserSignedUpEvent event) {
        users.findById(event.userId()).ifPresent(this::sendVerification);
    }

    @Transactional
    public void resendVerification(UUID userId) {
        if (!limiter.tryConsume(userId.toString(), RESEND)) {
            throw new TooManyRequestsException();
        }
        users.findById(userId).filter(u -> u.getEmailVerifiedAt() == null).ifPresent(this::sendVerification);
    }

    @Transactional
    public void verifyEmail(String token) {
        UUID userId = tokens.consume(token, AuthTokenType.VERIFY_EMAIL);
        users.findById(userId).ifPresent(u -> {
            if (u.getEmailVerifiedAt() == null) {
                u.setEmailVerifiedAt(clock.instant());
            }
        });
    }

    /** Always succeeds from the caller's point of view, so it can't reveal which emails have accounts. */
    @Transactional
    public void forgotPassword(String normalisedEmail) {
        if (!limiter.tryConsume(normalisedEmail, FORGOT_PER_EMAIL)) {
            return;
        }
        users.findByEmail(normalisedEmail)
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .ifPresent(u -> {
                    String token = tokens.issue(u.getId(), AuthTokenType.RESET_PASSWORD, RESET_TTL);
                    email.send(templates.resetPassword(u.getEmail(), firstName(u), link("/reset-password", token)));
                });
    }

    /** Policy check and hashing happen first, outside any transaction; then one short write. */
    public void resetPassword(String token, String newPassword) {
        passwordPolicy.validate(newPassword); // before consuming, so a rejected password keeps the link usable
        String hash = encoder.encode(newPassword);
        UUID userId = tx.execute(status -> {
            UUID id = tokens.consume(token, AuthTokenType.RESET_PASSWORD);
            jdbc.sql("update users set password_hash = :hash, failed_login_count = 0, locked_until = null where id = :id")
                    .param("hash", hash).param("id", id).update();
            return id;
        });
        sessions.invalidateAll(userId);
        users.findById(userId).ifPresent(u -> email.send(templates.passwordChanged(u.getEmail(), firstName(u))));
    }

    private void sendVerification(User u) {
        String token = tokens.issue(u.getId(), AuthTokenType.VERIFY_EMAIL, VERIFY_TTL);
        email.send(templates.verifyEmail(u.getEmail(), firstName(u), link("/verify-email", token)));
    }

    private String link(String path, String token) {
        return UriComponentsBuilder.fromUriString(props.frontendUrl()).path(path).queryParam("token", token).toUriString();
    }

    private static String firstName(User u) {
        String n = u.getFullName();
        int space = n.indexOf(' ');
        return (space > 0 ? n.substring(0, space) : n).toLowerCase(java.util.Locale.ROOT);
    }
}
