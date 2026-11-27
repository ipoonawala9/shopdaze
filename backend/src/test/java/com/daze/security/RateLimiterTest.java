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
}
