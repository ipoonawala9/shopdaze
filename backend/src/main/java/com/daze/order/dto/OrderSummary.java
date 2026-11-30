package com.daze.order.dto;

import java.time.Instant;

public record OrderSummary(String number, String status, String statusLabel, Instant createdAt, long total, int itemCount, String firstImage,
        String kind) {}
