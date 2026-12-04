package com.daze.admin.catalog.dto;

import java.util.UUID;

/** A product pinned in another's "complete the look", as the editor lists it. */
public record PairingView(UUID productId, String slug, String name, String status, String imageUrl) {}
