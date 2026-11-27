package com.daze.support;

import com.daze.auth.PwnedPasswordChecker;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Deterministic stand-ins shared by all API tests (one Spring context). */
@TestConfiguration(proxyBeanMethods = false)
public class TestBeans {

    public static final Set<String> PWNED = Set.of("Password12345", "iloveyou12345");

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock();
    }

    @Bean
    @Primary
    PwnedPasswordChecker fakePwnedChecker() {
        return PWNED::contains;
    }

    @Bean
    @Primary
    CountingPasswordEncoder countingPasswordEncoder() {
        return new CountingPasswordEncoder(Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8());
    }

    /** A clock tests can move forward. Call {@link #reset()} in @BeforeEach when you use it. */
    public static final class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.now());

        public void advance(Duration d) { now.updateAndGet(i -> i.plus(d)); }
        public void reset() { now.set(Instant.now()); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    }

    /** Wraps the real encoder and counts hashing work, to prove oversized input never reaches it. */
    public static final class CountingPasswordEncoder implements PasswordEncoder {
        private final PasswordEncoder delegate;
        public final AtomicInteger calls = new AtomicInteger();

        CountingPasswordEncoder(PasswordEncoder delegate) { this.delegate = delegate; }
        @Override public String encode(CharSequence raw) { calls.incrementAndGet(); return delegate.encode(raw); }
        @Override public boolean matches(CharSequence raw, String encoded) { calls.incrementAndGet(); return delegate.matches(raw, encoded); }
    }
}
