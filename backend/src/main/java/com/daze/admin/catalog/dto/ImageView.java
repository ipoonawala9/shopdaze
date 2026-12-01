package com.daze.admin.catalog.dto;

import java.util.UUID;

/** One photo or video of a product; {@code posterUrl} is a still frame and only set for videos. */
public record ImageView(UUID id, String url, String alt, int sortOrder, String kind, String posterUrl) {}
