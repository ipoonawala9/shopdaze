package com.daze.admin.orders.dto;

import java.time.Instant;

/**
 * One order in the admin lists. {@code label} is what the customer sees; {@code customerName} is the name the order
 * ships to; {@code shipmentStatus} is the live shipment's status, else the latest one's (FAILED, CANCELLED), or null.
 * {@code refundPending}: an admin's refund is still waiting on Razorpay, so the order can't be shipped until it's settled.
 */
public record AdminOrderRow(String number, Instant createdAt, String status, String label, String kind, String customerName, String email,
        long totalPaise, int itemCount, String shipmentStatus, boolean refundPending) {}
