package com.daze.config;

import com.daze.common.ServiceBusyException;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Caps how many password hashes run at once. Argon2 uses ~16 MiB per hash and virtual threads
 * don't limit concurrency, so a burst of logins could otherwise exhaust a 512 MB server.
 * Callers that can't get a permit within {@code wait} get a 503 instead of queueing forever.
 */
public class BoundedPasswordEncoder implements PasswordEncoder {

    private final PasswordEncoder delegate;
    private final Semaphore permits;
    private final Duration wait;

    public BoundedPasswordEncoder(PasswordEncoder delegate, int permits, Duration wait) {
        this.delegate = delegate;
        this.permits = new Semaphore(permits, true);
        this.wait = wait;
    }

    @Override
    public String encode(CharSequence raw) {
        acquire();
        try {
            return delegate.encode(raw);
        } finally {
            permits.release();
        }
    }

    @Override
    public boolean matches(CharSequence raw, String encoded) {
        acquire();
        try {
            return delegate.matches(raw, encoded);
        } finally {
            permits.release();
        }
    }

    private void acquire() {
        try {
            if (!permits.tryAcquire(wait.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ServiceBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceBusyException();
        }
    }
}
