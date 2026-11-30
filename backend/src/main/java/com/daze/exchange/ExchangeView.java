package com.daze.exchange;

import java.time.Instant;
import java.util.UUID;

public record ExchangeView(UUID id, String orderNumber, String productName, String fromSize, String toSize, int qty, String status,
        Instant createdAt) {}
