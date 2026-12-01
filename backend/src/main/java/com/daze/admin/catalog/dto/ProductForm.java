package com.daze.admin.catalog.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Everything an admin edits on a product. {@code expectedUpdatedAt} is required on edits and ignored on create. */
public record ProductForm(String name, String slug, String nickname, String description, String fabricCare, String sizeFit,
        String colourLabel, List<String> colourFamilies, List<String> patternTags, UUID categoryId, List<UUID> collectionIds,
        long mrpPaise, long salePricePaise, int weightGrams, String hsnCode, boolean featured, Integer featuredRank,
        Instant expectedUpdatedAt) {}
