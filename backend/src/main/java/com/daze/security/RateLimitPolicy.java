package com.daze.security;

import java.time.Duration;

/** A named limit: at most {@code capacity} calls per {@code window}, refilled gradually. */
public record RateLimitPolicy(String name, int capacity, Duration window) {}
