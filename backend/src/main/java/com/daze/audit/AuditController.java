package com.daze.audit;

import com.daze.audit.dto.AuditEntry;
import com.daze.audit.dto.AuditFilter;
import com.daze.common.BadRequestException;
import com.daze.common.PageResult;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only view of the audit log. There is deliberately no write endpoint. */
@RestController
@RequestMapping("/api/admin/audit")
class AuditController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int MAX = 100;

    private final AuditQuery query;

    AuditController(AuditQuery query) {
        this.query = query;
    }

    /** {@code from} and {@code to} are an instant (2026-12-01T10:00:00Z) or an India date (2026-12-01; {@code to} then includes that day). */
    @GetMapping
    PageResult<AuditEntry> search(@RequestParam(required = false) String actor, @RequestParam(required = false) String action,
            @RequestParam(required = false) String entity, @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(defaultValue = "0") int page) {
        UUID actorId;
        try {
            actorId = blank(actor) == null ? null : UUID.fromString(actor.strip());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("actor must be an admin id");
        }
        AuditFilter filter = new AuditFilter(actorId, text(action), text(entity), text(entityId), instant(from, false), instant(to, true));
        return query.search(filter, page);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String text(String s) {
        String v = blank(s);
        if (v == null) {
            return null;
        }
        v = v.strip();
        return v.length() > MAX ? v.substring(0, MAX) : v;
    }

    private static Instant instant(String raw, boolean endOfDay) {
        if (blank(raw) == null) {
            return null;
        }
        String s = raw.strip();
        try {
            if (s.length() <= 10) {
                LocalDate d = LocalDate.parse(s);
                return (endOfDay ? d.plusDays(1) : d).atStartOfDay(IST).toInstant();
            }
            return Instant.parse(s);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("dates look like 2026-12-01 or 2026-12-01T10:00:00Z");
        }
    }
}
