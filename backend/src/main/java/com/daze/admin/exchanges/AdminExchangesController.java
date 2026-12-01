package com.daze.admin.exchanges;

import com.daze.admin.exchanges.dto.AdminExchangeRow;
import com.daze.admin.exchanges.dto.ExchangeNote;
import com.daze.audit.AuditService;
import com.daze.audit.AuditService.Actions;
import com.daze.common.PageResult;
import com.daze.exchange.ExchangeAdminService;
import com.daze.exchange.ExchangeView;
import com.daze.security.AuthenticatedUser;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The exchange queue and the shop's decisions. Each decision and its audit row commit together (the audit write runs
 * inside the service's transaction); the customer's email goes after the commit.
 */
@RestController
@RequestMapping("/api/admin/exchanges")
class AdminExchangesController {

    private final AdminExchangeQuery queue;
    private final ExchangeAdminService exchanges;
    private final AuditService audit;

    AdminExchangesController(AdminExchangeQuery queue, ExchangeAdminService exchanges, AuditService audit) {
        this.queue = queue;
        this.exchanges = exchanges;
        this.audit = audit;
    }

    @GetMapping
    PageResult<AdminExchangeRow> list(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        return queue.list(status, page);
    }

    @PostMapping("/{id}/approve")
    AdminExchangeRow approve(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody(required = false) ExchangeNote body) {
        String note = body == null ? null : body.note();
        exchanges.approve(id, note, audited(me, id, Actions.EXCHANGE_APPROVED, "REQUESTED", "note", note));
        return queue.get(id);
    }

    @PostMapping("/{id}/reject")
    AdminExchangeRow reject(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody ExchangeNote body) {
        exchanges.reject(id, body.reason(), audited(me, id, Actions.EXCHANGE_REJECTED, "REQUESTED", "reason", body.reason()));
        return queue.get(id);
    }

    @PostMapping("/{id}/received")
    AdminExchangeRow received(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id) {
        exchanges.markReceived(id, audited(me, id, Actions.EXCHANGE_RECEIVED, "APPROVED", null, null));
        return queue.get(id);
    }

    @PostMapping("/{id}/cancel")
    AdminExchangeRow cancel(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody(required = false) ExchangeNote body) {
        String reason = body == null ? null : body.reason();
        exchanges.cancelApproved(id, reason, audited(me, id, Actions.EXCHANGE_CANCELLED, "APPROVED", "reason", reason));
        return queue.get(id);
    }

    private Consumer<ExchangeView> audited(AuthenticatedUser me, UUID id, String action, String before, String field, String text) {
        return view -> {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("status", view.status());
            after.put("order", view.orderNumber());
            if (field != null && text != null && !text.isBlank()) {
                after.put(field, text.strip());
            }
            audit.record(me.id(), action, "exchange", id.toString(), Map.of("status", before), after);
        };
    }
}
