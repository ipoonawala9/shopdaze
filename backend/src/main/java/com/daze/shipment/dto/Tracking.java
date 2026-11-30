package com.daze.shipment.dto;

import com.daze.shipping.DelhiveryClient.TrackingEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** A shipment as the customer sees it: where it is, and Delhivery's scans, newest first. */
public record Tracking(String status, String statusLabel, String waybill, Instant shippedAt, Instant deliveredAt,
        List<TrackingEvent> events) {

    public static final Map<String, String> LABELS = Map.of(
            "MANIFESTED", "packed — waiting for pickup",
            "IN_TRANSIT", "on its way",
            "OUT_FOR_DELIVERY", "out for delivery",
            "DELIVERED", "delivered",
            "RTO", "returning to us",
            "LOST", "we're looking into it");
}
