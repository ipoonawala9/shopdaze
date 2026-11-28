package com.daze.common;

import java.text.NumberFormat;
import java.util.Locale;

/** Rupee formatting matching the storefront: 264700 paise -> "₹2,647" (Indian grouping, no decimals). */
public final class Money {

    private Money() {}

    public static String format(long paise) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.of("en", "IN"));
        f.setMaximumFractionDigits(0);
        f.setMinimumFractionDigits(0);
        return f.format(Math.round(paise / 100.0));
    }
}
