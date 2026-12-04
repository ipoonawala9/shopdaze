package com.daze.recommendation.dto;

import com.daze.catalog.dto.ProductCard;
import java.util.List;

/** The home page's personal row; {@code reason} is "picked for you" or, with nothing to go on, "bestsellers". */
public record ForYou(String reason, List<ProductCard> items) {}
