package com.daze.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    @Test
    void sixthCallInWindowIsRefused() {
        RateLimiter limiter = new RateLimiter();
        RateLimitPolicy policy = new RateLimitPolicy("login", 5, Duration.ofMinutes(15));
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume("1.1.1.1", policy)).isTrue();
        }
        assertThat(limiter.tryConsume("1.1.1.1", policy)).isFalse();
        assertThat(limiter.tryConsume("2.2.2.2", policy)).isTrue();
    }

    @Test
    void refillsOnTheApplicationClock() {
        com.daze.support.TestBeans.MutableClock clock = new com.daze.support.TestBeans.MutableClock();
        RateLimiter limiter = new RateLimiter(clock);
        RateLimitPolicy policy = new RateLimitPolicy("login", 5, Duration.ofMinutes(15));
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume("k", policy)).isTrue();
        }
        assertThat(limiter.tryConsume("k", policy)).isFalse();
        clock.advance(Duration.ofMinutes(16));
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume("k", policy)).isTrue();
        }
        assertThat(limiter.tryConsume("k", policy)).isFalse();
        // a test clock reset moves time backwards: no refill, no error
        clock.reset();
        assertThat(limiter.tryConsume("k", policy)).isFalse();
        assertThat(limiter.tryConsume("other", policy)).isTrue();
    }
}
