package com.daze.admin.catalog.dto;

/**
 * {@code discountPercent}: null = no discount, else 1–90 (% off MRP for every product in the collection while it's LIVE).
 * {@code state}: LIVE, COMING_SOON or HIDDEN (null = LIVE). {@code teaser}: up to 120 characters, e.g. "dropping 20 december".
 */
public record CollectionForm(String name, String slug, String description, String bannerUrl, int sortOrder, boolean isNew,
        Integer discountPercent, String state, String teaser) {}
