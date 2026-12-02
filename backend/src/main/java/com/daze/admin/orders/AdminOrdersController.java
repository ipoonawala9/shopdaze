package com.daze.admin.orders;

import com.daze.admin.auth.StepUp;
import com.daze.admin.orders.dto.AdminOrderDetail;
import com.daze.admin.orders.dto.AdminOrderRow;
import com.daze.admin.orders.dto.NoteRequest;
import com.daze.admin.orders.dto.NoteView;
import com.daze.admin.orders.dto.RefundRequest;
import com.daze.admin.orders.dto.RefundView;
import com.daze.admin.orders.dto.SettleRequest;
import com.daze.common.PageResult;
import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Orders for the admin: list, to-pack queue, detail (audited), notes, and refunds (step-up). */
@RestController
@RequestMapping("/api/admin")
class AdminOrdersController {

    private final AdminOrderQuery orders;
    private final OrderNotes notes;
    private final RefundService refunds;
    private final StepUp stepUp;

    AdminOrdersController(AdminOrderQuery orders, OrderNotes notes, RefundService refunds, StepUp stepUp) {
        this.orders = orders;
        this.notes = notes;
        this.refunds = refunds;
        this.stepUp = stepUp;
    }

    @GetMapping("/orders")
    PageResult<AdminOrderRow> list(@RequestParam(required = false) String status, @RequestParam(required = false) String kind,
            @RequestParam(required = false) String refund, @RequestParam(required = false) String q, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page) {
        return orders.list(status, kind, refund, q, from, to, page);
    }

    @GetMapping("/orders/to-pack")
    List<AdminOrderRow> toPack() {
        return orders.toPack();
    }

    @GetMapping("/orders/{number}")
    AdminOrderDetail detail(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number) {
        return orders.view(me.id(), number);
    }

    @PostMapping("/orders/{number}/notes")
    ResponseEntity<NoteView> addNote(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number, @RequestBody NoteRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(notes.add(me.id(), number, body.body()));
    }

    @PostMapping("/orders/{number}/refunds")
    ResponseEntity<RefundView> refund(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number, @RequestBody RefundRequest body,
            HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        long amount = body.amountPaise() == null ? 0 : body.amountPaise();
        RefundView view = refunds.refund(me.id(), number, amount, body.reason(), Boolean.TRUE.equals(body.restock()));
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @PostMapping("/refunds/{id}/settle")
    RefundView settle(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody SettleRequest body,
            HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        return refunds.settle(me.id(), id, body.outcome(), body.razorpayRefundId());
    }
}
