package com.daze.admin.users.dto;

import java.time.Instant;
import java.util.UUID;

/** {@code lastSeenAt}: the latest sign-in or enrolment on any of their browsers, or null. */
public record AdminAccount(UUID id, String email, String fullName, String status, boolean mfaEnabled, Instant lastSeenAt,
        Instant createdAt) {}
