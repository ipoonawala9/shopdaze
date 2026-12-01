package com.daze.admin.orders.dto;

import java.time.Instant;
import java.util.UUID;

/** A refund on an order: AUTO (Plan 2's duplicate/sold-out refunds) or MANUAL (an admin's). */
public record RefundView(UUID id, long amountPaise, String status, String kind, String reason, String razorpayRefundId, Instant createdAt) {}
