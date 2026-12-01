package com.daze.admin.orders.dto;

import java.time.Instant;

/** A Razorpay payment on an order. {@code amountPaise} is null until Razorpay's webhook reports the captured amount. */
public record PaymentView(String paymentId, String status, Long amountPaise, String method, Instant createdAt) {}
