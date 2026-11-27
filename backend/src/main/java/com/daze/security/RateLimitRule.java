package com.daze.security;

import org.springframework.http.HttpMethod;

/** Applies a policy, keyed by client IP, to requests matching a method and path pattern. */
public record RateLimitRule(HttpMethod method, String pathPattern, RateLimitPolicy policy) {}
