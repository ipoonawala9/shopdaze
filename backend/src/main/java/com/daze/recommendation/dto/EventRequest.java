package com.daze.recommendation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A browsing event from the storefront. Purchases aren't events: they're read from orders. */
public record EventRequest(
        @NotNull @Pattern(regexp = "VIEW|ADD_TO_CART") String type,
        @NotNull @Pattern(regexp = "[a-z0-9-]{1,120}") String slug) {}
