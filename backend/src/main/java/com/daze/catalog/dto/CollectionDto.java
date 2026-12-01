package com.daze.catalog.dto;

/** A public collection. {@code state} is LIVE or COMING_SOON (HIDDEN ones are never shown). */
public record CollectionDto(String slug, String name, String description, String bannerUrl, boolean isNew,
        Integer discountPercent, String state, String teaser) {}
