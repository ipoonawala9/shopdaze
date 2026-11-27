package com.daze.catalog.dto;

import java.util.List;

public record Facets(List<String> sizes, List<String> colours, long minPrice, long maxPrice) {}
