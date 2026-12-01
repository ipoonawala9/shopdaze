package com.daze.admin.orders;

import com.daze.admin.orders.dto.CancelShipmentRequest;
import com.daze.admin.orders.dto.PickupRequest;
import com.daze.admin.orders.dto.WaybillRequest;
import com.daze.audit.AuditService;
import com.daze.security.AuthenticatedUser;
import com.daze.shipment.PickupView;
import com.daze.shipment.ShipmentService;
import com.daze.shipment.ShipmentView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shipping actions for the admin, delegating to {@link ShipmentService}. Recording a waybill and marking a shipment cancelled
 * are database-only, so they run with their audit row in one transaction. Creating a shipment and booking a pickup call the
 * carrier, which never happens inside a transaction, so their audit row is written once the action has succeeded.
 */
@RestController
@RequestMapping("/api/admin")
class ShipmentAdminController {

    private final ShipmentService shipments;
    private final TransactionTemplate tx;
    private final AuditService audit;

    ShipmentAdminController(ShipmentService shipments, TransactionTemplate tx, AuditService audit) {
        this.shipments = shipments;
        this.tx = tx;
        this.audit = audit;
    }

    @PostMapping("/orders/{number}/shipment")
    ShipmentView create(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number) {
        ShipmentView view = shipments.create(number);
        audit.recordNow(me.id(), AuditService.Actions.SHIPMENT_CREATED, "order", number, null, after(view));
        return view;
    }

    /** Audited (LABEL_DOWNLOADED): the label shows the customer's name, phone and address. */
    @GetMapping("/orders/{number}/shipment/label")
    ResponseEntity<byte[]> label(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number) {
        byte[] pdf = shipments.label(number);
        audit.recordNow(me.id(), AuditService.Actions.LABEL_DOWNLOADED, "order", number, null, null);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("label-" + number + ".pdf").build().toString())
                .body(pdf);
    }

    @PostMapping("/orders/{number}/shipment/record")
    ShipmentView record(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number, @RequestBody WaybillRequest body) {
        return tx.execute(status -> {
            ShipmentView view = shipments.recordExisting(number, body.waybill());
            audit.record(me.id(), AuditService.Actions.SHIPMENT_RECORDED, "order", number, null, after(view));
            return view;
        });
    }

    @PostMapping("/orders/{number}/shipment/cancel")
    ShipmentView cancel(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number, @RequestBody CancelShipmentRequest body) {
        return tx.execute(status -> {
            ShipmentView view = shipments.markCancelled(number, body.reason());
            audit.record(me.id(), AuditService.Actions.SHIPMENT_CANCELLED, "order", number, Map.of("status", "MANIFESTED"), after(view));
            return view;
        });
    }

    @PostMapping("/pickups")
    ResponseEntity<PickupView> schedulePickup(@AuthenticationPrincipal AuthenticatedUser me, @RequestBody PickupRequest body) {
        int count = body.expectedCount() == null ? 0 : body.expectedCount();
        UUID id = shipments.schedulePickup(body.date(), body.time(), count);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("date", String.valueOf(body.date()));
        after.put("time", String.valueOf(body.time()));
        after.put("expectedCount", count);
        audit.recordNow(me.id(), AuditService.Actions.PICKUP_SCHEDULED, "pickup", id.toString(), null, after);
        PickupView view = shipments.recentPickups().stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @GetMapping("/pickups")
    List<PickupView> pickups() {
        return shipments.recentPickups();
    }

    private static Map<String, Object> after(ShipmentView view) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", view.status());
        m.put("waybill", view.waybill());
        if (view.failureReason() != null) {
            m.put("reason", view.failureReason());
        }
        return m;
    }
}
