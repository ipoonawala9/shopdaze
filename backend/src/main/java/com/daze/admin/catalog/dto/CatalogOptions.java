package com.daze.admin.catalog.dto;

import java.util.List;
import java.util.UUID;

/** What the product form's category and collection pickers offer. */
public record CatalogOptions(List<Option> categories, List<Option> collections) {

    public record Option(UUID id, String slug, String name) {}
}
