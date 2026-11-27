package com.daze.catalog;

import com.daze.common.BadRequestException;
import com.daze.common.TextSanitizer;
import java.util.Set;
import java.util.regex.Pattern;

/** A validated, normalised product listing request. Safe to use as a cache key. */
public record ProductQuery(
        String q, String category, String collection, Set<String> sizes, Set<String> colours,
        Long minPrice, Long maxPrice, Boolean onSale, ProductSort sort, int page, int pageSize) {

    public static final int DEFAULT_PAGE_SIZE = 24;
    public static final int MAX_PAGE_SIZE = 48;
    public static final int MAX_QUERY_LENGTH = 100;
    static final Set<String> SIZES = Set.of("XS", "S", "M", "L");
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9-]{1,60}$");
    private static final Pattern COLOUR = Pattern.compile("^[a-z-]{1,20}$");

    public ProductQuery {
        q = TextSanitizer.stripControl(q);
        q = q == null || q.isBlank() ? null : truncate(q.strip());
        category = slugOrNull(category, "category");
        collection = slugOrNull(collection, "collection");
        sizes = sizes == null ? Set.of() : Set.copyOf(sizes);
        colours = colours == null ? Set.of() : Set.copyOf(colours);
        for (String s : sizes) {
            if (!SIZES.contains(s)) {
                throw new BadRequestException("unknown size: use XS, S, M or L");
            }
        }
        for (String c : colours) {
            if (!COLOUR.matcher(c).matches()) {
                throw new BadRequestException("invalid colour");
            }
        }
        if ((minPrice != null && minPrice < 0) || (maxPrice != null && maxPrice < 0)) {
            throw new BadRequestException("prices must be positive");
        }
        if (page < 0) {
            throw new BadRequestException("page must be 0 or more");
        }
        pageSize = Math.clamp(pageSize, 1, MAX_PAGE_SIZE);
    }

    private static String truncate(String s) {
        return s.codePointCount(0, s.length()) <= MAX_QUERY_LENGTH ? s : s.substring(0, s.offsetByCodePoints(0, MAX_QUERY_LENGTH));
    }

    private static String slugOrNull(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!SLUG.matcher(value).matches()) {
            throw new BadRequestException("invalid " + field);
        }
        return value;
    }
}
