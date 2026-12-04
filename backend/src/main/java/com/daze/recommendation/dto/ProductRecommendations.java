package com.daze.recommendation.dto;

import com.daze.catalog.dto.ProductCard;
import java.util.List;

/** The rows under a product: pieces that go with it, then pieces like it. No piece appears in both. */
public record ProductRecommendations(List<ProductCard> completeTheLook, List<ProductCard> youMayAlsoLike) {}
