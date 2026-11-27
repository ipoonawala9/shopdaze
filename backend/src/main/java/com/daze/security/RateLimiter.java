package com.daze.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** In-memory token-bucket rate limiter. One backend instance, so local state is enough. */
@Component
public class RateLimiter {

    public record Result(boolean allowed, long retryAfterSeconds) {}

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1))
            .maximumSize(100_000)
            .build();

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

    private static Bucket newBucket(RateLimitPolicy policy) {
        return Bucket.builder()
                .addLimit(limit -> limit.capacity(policy.capacity()).refillGreedy(policy.capacity(), policy.window()))
                .build();
    }
}
