package com.daze.admin.catalog.dto;

import java.time.Instant;

/**
 * {@code discountPercent}: null = no discount, else 1–90 (% off MRP for every product in the collection while it's LIVE).
 * {@code state}: LIVE, COMING_SOON or HIDDEN (null = LIVE). {@code teaser}: up to 120 characters, e.g. "dropping 20 december".
 * {@code expectedUpdatedAt} (edits only): the collection's {@code updatedAt} when the editor opened; 409 if it has changed since.
 */
public record CollectionForm(String name, String slug, String description, String bannerUrl, int sortOrder, boolean isNew,
        Integer discountPercent, String state, String teaser, Instant expectedUpdatedAt) {}
