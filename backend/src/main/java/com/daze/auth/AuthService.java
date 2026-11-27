package com.daze.auth;

import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.TextSanitizer;
import com.daze.common.UnauthorizedException;
import com.daze.user.User;
import com.daze.user.UserRepository;
import com.daze.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_FOR = Duration.ofMinutes(15);
    private static final String INVALID = "invalid email or password";

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy passwordPolicy;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private volatile String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, PasswordPolicy passwordPolicy,
            ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.passwordPolicy = passwordPolicy;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public User signup(String email, String password, String rawName) {
        String name = cleanName(rawName);
        passwordPolicy.validate(password);
        if (users.existsByEmail(email)) {
            throw new ConflictException("an account with this email already exists");
        }
        User user = users.saveAndFlush(new User(email, encoder.encode(password), name, clock.instant())); // flushed: listeners write rows referencing it via JDBC
        events.publishEvent(new UserSignedUpEvent(user.getId()));
        return user;
    }

    /** Checks credentials. Unknown emails, wrong passwords, locked and disabled accounts all look the same. */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public User login(String email, String password) {
        User user = users.findByEmail(email).orElse(null);
        if (user == null) {
            encoder.matches(password, dummyHash()); // same work as a real check, so timing doesn't leak
            throw new UnauthorizedException(INVALID);
        }
        if (user.getStatus() != UserStatus.ACTIVE || user.isLocked(clock.instant())) {
            throw new UnauthorizedException(INVALID);
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(clock.instant(), MAX_FAILURES, LOCK_FOR);
            throw new UnauthorizedException(INVALID);
        }
        user.recordSuccessfulLogin();
        return user;
    }

    public static String cleanName(String raw) {
        String name = TextSanitizer.cleanName(raw);
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 80) {
            throw new BadRequestException("name must be 1–80 characters");
        }
        return name;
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
