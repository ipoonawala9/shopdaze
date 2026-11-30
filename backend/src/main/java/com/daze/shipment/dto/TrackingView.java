package com.daze.shipment.dto;

import java.time.Instant;

/** The public tracking page's answer. Deliberately no address lines, phone or items. */
public record TrackingView(String orderNumber, String statusLabel, Instant placedAt, String deliveryCity, Tracking tracking) {}
