package com.daze.audit.dto;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record AuditEntry(
        long id,
        Instant at,
        UUID actorId,
        String actorEmail,
        String action,
        String entity,
        String entityId,
        JsonNode before,
        JsonNode after,
        String ip) {}
