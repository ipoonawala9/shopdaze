package com.daze.catalog.dto;

import java.util.List;

public record ProductPage(List<ProductCard> items, long total, int page, int pageSize, Facets facets) {}
