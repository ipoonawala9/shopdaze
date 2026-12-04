package com.daze.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * In-memory token-bucket rate limiter. One backend instance, so local state is enough. Buckets refill on the
 * application {@link Clock}, so lockout and limit windows move together in tests.
 */
@Component
public class RateLimiter {

    public record Result(boolean allowed, long retryAfterSeconds) {}

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofDays(1)) // the longest window, so a daily bucket isn't forgotten early
            .maximumSize(100_000)
            .build();
    private final TimeMeter time;

    public RateLimiter() {
        this(Clock.systemUTC());
    }

    @Autowired
    public RateLimiter(Clock clock) {
        Instant origin = clock.instant();
        this.time = new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                return Duration.between(origin, clock.instant()).toNanos();
            }

            @Override
            public boolean isWallClockBased() {
                return true;
            }
        };
    }

    public boolean tryConsume(String key, RateLimitPolicy policy) {
        return consume(key, policy).allowed();
    }

    public Result consume(String key, RateLimitPolicy policy) {
        Bucket bucket = buckets.get(policy.name() + ":" + key, k -> newBucket(policy));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return new Result(true, 0);
        }
        long seconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        return new Result(false, seconds);
    }

    private Bucket newBucket(RateLimitPolicy policy) {
        return Bucket.builder()
                .withCustomTimePrecision(time)
                .addLimit(limit -> limit.capacity(policy.capacity()).refillGreedy(policy.capacity(), policy.window()))
                .build();
    }
}
