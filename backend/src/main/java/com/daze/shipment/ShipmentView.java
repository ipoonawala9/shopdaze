package com.daze.shipment;

import com.daze.shipping.DelhiveryClient.TrackingEvent;
import java.util.List;

/**
 * A shipment as the shop sees it. {@code failureReason} is why it FAILED, or the admin's reason for marking it
 * CANCELLED. {@code events} are the carrier's scans, newest first (empty until the carrier has scanned it, and in the
 * answers to create/record).
 */
public record ShipmentView(String orderNumber, String status, String waybill, String failureReason, List<TrackingEvent> events) {

    public ShipmentView(String orderNumber, String status, String waybill, String failureReason) {
        this(orderNumber, status, waybill, failureReason, List.of());
    }
}
