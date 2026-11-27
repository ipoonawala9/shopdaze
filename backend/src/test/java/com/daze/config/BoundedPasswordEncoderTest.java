package com.daze.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.common.ServiceBusyException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class BoundedPasswordEncoderTest {

    /** A delegate that blocks until released, standing in for a slow, memory-hungry Argon2 hash. */
    static final class BlockingEncoder implements PasswordEncoder {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        @Override public String encode(CharSequence raw) { await(); return "h"; }
        @Override public boolean matches(CharSequence raw, String encoded) { await(); return true; }
        private void await() {
            entered.countDown();
            try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    @Test
    void refusesWorkBeyondThePermitsInsteadOfQueueingForever() throws Exception {
        BlockingEncoder slow = new BlockingEncoder();
        PasswordEncoder bounded = new BoundedPasswordEncoder(slow, 1, Duration.ofMillis(200));
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            pool.submit(() -> bounded.encode("first"));
            assertThat(slow.entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> bounded.matches("second", "h")).isInstanceOf(ServiceBusyException.class);
            slow.release.countDown();
        }
        assertThat(bounded.matches("third", "h")).isTrue();
    }
}
