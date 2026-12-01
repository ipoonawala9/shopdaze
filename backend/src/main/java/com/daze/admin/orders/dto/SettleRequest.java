package com.daze.admin.orders.dto;

/** {@code outcome} SUCCEEDED (with Razorpay's refund id) or FAILED. */
public record SettleRequest(String outcome, String razorpayRefundId) {}
