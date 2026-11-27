package com.daze.catalog;

import com.daze.common.BadRequestException;
import java.util.Locale;

public enum ProductSort {
    FEATURED, NEWEST, PRICE_ASC, PRICE_DESC, BESTSELLING;

    /** Parses the query value ({@code featured|newest|price_asc|price_desc|bestselling}); null stays null. */
    public static ProductSort fromParam(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("unknown sort: use featured, newest, price_asc, price_desc or bestselling");
        }
    }
}
