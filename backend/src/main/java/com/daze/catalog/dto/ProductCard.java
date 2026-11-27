package com.daze.catalog.dto;

public record ProductCard(
        String slug, String name, String colourLabel, long mrp, long salePrice, int discountPercent,
        String image, String hoverImage, boolean soldOut) {

    public static int discountPercent(long mrp, long sale) {
        return mrp <= 0 ? 0 : (int) Math.round(100.0 * (mrp - sale) / mrp);
    }
}
