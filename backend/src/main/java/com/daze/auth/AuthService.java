package com.daze.auth;

import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.PhoneNumbers;
import com.daze.common.TextSanitizer;
import com.daze.common.UnauthorizedException;
import com.daze.user.Role;
import com.daze.user.User;
import com.daze.user.UserRepository;
import com.daze.user.UserStatus;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Signup and login. Slow work (the breach check over HTTP, Argon2 hashing) runs before any
 * database transaction opens, so a burst of signups can't tie up the 5-connection pool.
 */
@Service
public class AuthService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_FOR = Duration.ofMinutes(15);
    private static final String INVALID = "invalid email or password";
    private static final String DUPLICATE = "an account with this email already exists";

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy passwordPolicy;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final JdbcClient jdbc;
    private final Clock clock;
    private volatile String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, PasswordPolicy passwordPolicy,
            ApplicationEventPublisher events, TransactionTemplate tx, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.passwordPolicy = passwordPolicy;
        this.events = events;
        this.tx = tx;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public User signup(String email, String password, String rawName, String rawPhone) {
        String name = cleanName(rawName);
        String phone = PhoneNumbers.normalise(rawPhone);
        if (users.existsByEmail(email)) { // cheap early answer; insertUser still guards the race
            throw new ConflictException(DUPLICATE);
        }
        passwordPolicy.validate(password);
        return insertUser(email, encoder.encode(password), name, phone);
    }

    /** The short transactional part of signup. A concurrent duplicate surfaces as 409, never a logged 500. */
    User insertUser(String email, String passwordHash, String name, String phone) {
        try {
            return tx.execute(status -> {
                // flushed now: signup listeners write rows that reference this user via JDBC
                User user = new User(email, passwordHash, name, clock.instant());
                user.setPhone(phone);
                user = users.saveAndFlush(user);
                events.publishEvent(new UserSignedUpEvent(user.getId()));
                return user;
            });
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException(DUPLICATE);
        }
    }

    /**
     * Checks credentials. Unknown emails, wrong passwords, locked and disabled accounts all get the
     * same answer after the same amount of hashing, so neither the response nor its timing leaks state.
     */
    public User login(String email, String password) {
        User user = users.findByEmail(email).orElse(null);
        boolean matches = encoder.matches(password, user == null ? dummyHash() : user.getPasswordHash());
        // admins sign in only through the admin login (with a second factor); no failure is counted here
        if (user == null || user.getRole() == Role.ADMIN || user.getStatus() != UserStatus.ACTIVE
                || user.isLocked(clock.instant())) {
            throw new UnauthorizedException(INVALID);
        }
        if (!matches) {
            recordFailure(user.getId());
            throw new UnauthorizedException(INVALID);
        }
        clearFailures(user.getId());
        return user;
    }

    /** One atomic statement, so parallel wrong guesses can't each read the same count. */
    private void recordFailure(UUID userId) {
        jdbc.sql("""
                        update users set
                          locked_until = case when failed_login_count + 1 >= :max then :lockUntil else locked_until end,
                          failed_login_count = case when failed_login_count + 1 >= :max then 0 else failed_login_count + 1 end
                        where id = :id""")
                .param("max", MAX_FAILURES)
                .param("lockUntil", Timestamp.from(clock.instant().plus(LOCK_FOR)))
                .param("id", userId)
                .update();
    }

    void clearFailures(UUID userId) {
        jdbc.sql("update users set failed_login_count = 0, locked_until = null where id = :id").param("id", userId).update();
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
