package com.daze.admin.catalog.dto;

import java.util.UUID;

/** {@code held} = units in open, unexpired checkout holds. */
public record VariantView(UUID id, String size, String sku, int stock, int held) {}
