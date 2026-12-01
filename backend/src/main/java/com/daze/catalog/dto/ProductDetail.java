package com.daze.catalog.dto;

import java.util.List;

/** Full product for the product page. Exposes in-stock flags, never stock counts. */
public record ProductDetail(
        String slug, String name, String nickname, String colourLabel, long mrp, long salePrice, int discountPercent,
        String image, String hoverImage, boolean soldOut, String description, String fabricCare, String sizeFit,
        CategoryRef category, List<ImageDto> images, List<SizeDto> sizes) {

    public record CategoryRef(String slug, String name) {}

    /** A photo or video; {@code posterUrl} is a still frame, set for videos only. */
    public record ImageDto(String url, String alt, String kind, String posterUrl) {}

    public record SizeDto(String size, boolean inStock) {}
}
