package com.daze.catalog.dto;

import java.util.List;

/** A product in a list. {@code photos} holds up to six still photos, in order. */
public record ProductCard(
        String slug, String name, String colourLabel, long mrp, long salePrice, int discountPercent,
        String image, String hoverImage, boolean soldOut, List<String> photos) {

    public static int discountPercent(long mrp, long sale) {
        return mrp <= 0 ? 0 : (int) Math.round(100.0 * (mrp - sale) / mrp);
    }
}
