package com.daze.admin.catalog.dto;

import java.time.Instant;
import java.util.UUID;

/** {@code salePricePaise} is the product's own price (what the form edits); {@code pricePaise} is what shoppers pay now. */
public record AdminProductRow(UUID id, String slug, String name, String status, long salePricePaise, long pricePaise, long mrpPaise,
        int stockTotal, String imageUrl, Instant updatedAt) {}
