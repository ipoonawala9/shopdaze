package com.daze.audit.dto;

import java.time.Instant;
import java.util.UUID;

public record AuditFilter(UUID actorId, String action, String entity, String entityId, Instant from, Instant to) {}
