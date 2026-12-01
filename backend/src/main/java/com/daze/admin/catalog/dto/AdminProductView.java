package com.daze.admin.catalog.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminProductView(UUID id, String name, String slug, String nickname, String description, String fabricCare,
        String sizeFit, String colourLabel, List<String> colourFamilies, List<String> patternTags, UUID categoryId,
        List<UUID> collectionIds, long mrpPaise, long salePricePaise, int weightGrams, String hsnCode, boolean featured,
        Integer featuredRank, String status, Instant firstPublishedAt, Instant updatedAt, List<VariantView> variants,
        List<ImageView> images) {}
