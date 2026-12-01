package com.daze.admin.catalog.dto;

import java.util.UUID;

public record ImageView(UUID id, String url, String alt, int sortOrder) {}
