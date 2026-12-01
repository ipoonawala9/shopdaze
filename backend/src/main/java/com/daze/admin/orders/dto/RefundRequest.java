package com.daze.admin.orders.dto;

/** {@code restock}: put the items back in stock (full refunds before pickup only). */
public record RefundRequest(Long amountPaise, String reason, Boolean restock) {}
