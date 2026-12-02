package com.daze.admin.catalog.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminCollectionView(UUID id, String slug, String name, String description, String bannerUrl, int sortOrder,
        long productCount, boolean isNew, Integer discountPercent, String state, String teaser, Instant updatedAt) {}
