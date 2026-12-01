package com.daze.admin.users.dto;

import java.time.Instant;
import java.util.UUID;

public record PendingInvite(UUID id, String email, Instant createdAt, Instant expiresAt) {}
