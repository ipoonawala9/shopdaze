package com.daze.admin.exchanges.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One exchange request in the admin queue; {@code replacementNumber} is the ₹0 order once approved. */
public record AdminExchangeRow(UUID id, String orderNumber, String customerName, String productName, String fromSize, String toSize, int qty,
        String reason, List<String> photoUrls, String status, Instant createdAt, String replacementNumber) {}
