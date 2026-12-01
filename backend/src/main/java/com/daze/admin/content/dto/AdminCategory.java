package com.daze.admin.content.dto;

import java.util.UUID;

public record AdminCategory(UUID id, String slug, String name, String imageUrl, int sortOrder) {}
