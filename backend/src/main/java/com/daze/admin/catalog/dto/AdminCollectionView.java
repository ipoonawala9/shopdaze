package com.daze.admin.catalog.dto;

import java.util.UUID;

public record AdminCollectionView(UUID id, String slug, String name, String description, String bannerUrl, int sortOrder,
        long productCount) {}
