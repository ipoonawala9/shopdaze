package com.daze.admin.catalog.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminProductRow(UUID id, String slug, String name, String status, long salePricePaise, long mrpPaise,
        int stockTotal, String imageUrl, Instant updatedAt) {}
