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
import org.springframework.transaction.support.TransactionSynchronizationManager;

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
    FakePwnedChecker fakePwnedChecker() {
        return new FakePwnedChecker();
    }

    /** Known-breached passwords from {@link #PWNED}; records whether it was called inside a DB transaction. */
    public static final class FakePwnedChecker implements PwnedPasswordChecker {
        public final AtomicInteger calls = new AtomicInteger();
        public final AtomicInteger callsInTransaction = new AtomicInteger();

        @Override
        public boolean isPwned(String raw) {
            calls.incrementAndGet();
            if (TransactionSynchronizationManager.isActualTransactionActive()) callsInTransaction.incrementAndGet();
            return PWNED.contains(raw);
        }
    }

    @Bean
    @Primary
    FakeDelhiveryClient fakeDelhiveryClient() {
        return new FakeDelhiveryClient();
    }

    @Bean
    @Primary
    FakeRazorpayClient fakeRazorpayClient() {
        return new FakeRazorpayClient();
    }

    /**
     * Records Razorpay calls instead of making them; can be told to fail the next call ({@link #failNext}: no answer,
     * like a timeout) or to have Razorpay refuse the next refund ({@link #rejectNext}: its error description).
     */
    public static final class FakeRazorpayClient implements com.daze.payment.RazorpayClient {
        public final java.util.List<String> createdReceipts = new java.util.concurrent.CopyOnWriteArrayList<>();
        public final java.util.List<String> refundedPayments = new java.util.concurrent.CopyOnWriteArrayList<>();
        public final java.util.List<Long> refundedAmounts = new java.util.concurrent.CopyOnWriteArrayList<>();
        public final java.util.concurrent.atomic.AtomicBoolean failNext = new java.util.concurrent.atomic.AtomicBoolean();
        public final AtomicReference<String> rejectNext = new AtomicReference<>();
        public final AtomicInteger refundCalls = new AtomicInteger();
        public final AtomicInteger refundCallsInTransaction = new AtomicInteger();
        public volatile long refundDelayMs;
        private final AtomicInteger seq = new AtomicInteger();

        public void reset() {
            failNext.set(false);
            rejectNext.set(null);
            refundCalls.set(0);
            refundCallsInTransaction.set(0);
            refundDelayMs = 0;
        }

        @Override
        public com.daze.payment.RazorpayClient.RazorpayOrderRef createOrder(long amountPaise, String receipt, java.util.Map<String, String> notes) {
            if (failNext.getAndSet(false)) throw new com.daze.common.PaymentsUnavailableException();
            createdReceipts.add(receipt);
            return new com.daze.payment.RazorpayClient.RazorpayOrderRef("order_TEST" + seq.incrementAndGet(), amountPaise);
        }

        @Override
        public com.daze.payment.RazorpayClient.RazorpayRefundRef refund(String paymentId, long amountPaise, String reason) {
            refundCalls.incrementAndGet();
            if (TransactionSynchronizationManager.isActualTransactionActive()) refundCallsInTransaction.incrementAndGet();
            if (refundDelayMs > 0) {
                try {
                    Thread.sleep(refundDelayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failNext.getAndSet(false)) throw new com.daze.common.PaymentsUnavailableException();
            String rejection = rejectNext.getAndSet(null);
            if (rejection != null) throw new com.daze.payment.RazorpayRejectedException(rejection);
            refundedPayments.add(paymentId);
            refundedAmounts.add(amountPaise);
            return new com.daze.payment.RazorpayClient.RazorpayRefundRef("rfnd_TEST" + seq.incrementAndGet());
        }
    }

    @Bean
    @Primary
    RecordingRevalidator recordingRevalidator() {
        return new RecordingRevalidator();
    }

    /** Remembers the storefront cache tags the API asked to revalidate; nothing leaves the process. */
    public static final class RecordingRevalidator implements com.daze.storefront.StorefrontRevalidator {
        private final java.util.List<String> tags = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void revalidate(String tag) {
            tags.add(tag);
        }

        public java.util.List<String> tags() {
            return java.util.List.copyOf(tags);
        }

        public void clear() {
            tags.clear();
        }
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
        public final AtomicInteger callsInTransaction = new AtomicInteger();

        CountingPasswordEncoder(PasswordEncoder delegate) { this.delegate = delegate; }
        private void count() {
            calls.incrementAndGet();
            if (TransactionSynchronizationManager.isActualTransactionActive()) callsInTransaction.incrementAndGet();
        }
        @Override public String encode(CharSequence raw) { count(); return delegate.encode(raw); }
        @Override public boolean matches(CharSequence raw, String encoded) { count(); return delegate.matches(raw, encoded); }
    }

    @Bean
    @Primary
    FakeCloudinaryClient fakeCloudinaryClient() {
        return new FakeCloudinaryClient();
    }

    /** Remembers which images the server asked Cloudinary to delete; nothing leaves the process. */
    public static final class FakeCloudinaryClient implements com.daze.media.CloudinaryClient {
        private final java.util.List<String> destroyed = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void destroy(String publicId) {
            destroyed.add(publicId);
        }

        private final java.util.List<String> destroyedVideos = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void destroyVideo(String publicId) {
            destroyedVideos.add(publicId);
        }

        public java.util.List<String> destroyedVideos() {
            return java.util.List.copyOf(destroyedVideos);
        }

        public java.util.List<String> destroyed() {
            return java.util.List.copyOf(destroyed);
        }

        public void clear() {
            destroyedVideos.clear();
            destroyed.clear();
        }
    }
}
