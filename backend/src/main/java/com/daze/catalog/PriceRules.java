package com.daze.catalog;

/**
 * Where a shopper's price comes from: the {@code product_prices} view (V22). Its {@code price_paise} is the product's
 * own sale price, lowered by the largest discount among its LIVE collections (% off MRP, rounded down to whole
 * rupees), never raised. Every catalogue, bag, checkout and delivery-check read prices through these fragments; only
 * the admin product form reads and writes the product's own {@code sale_price_paise}.
 */
public final class PriceRules {

    private PriceRules() {}

    /** Joins the view for products aliased {@code p}; read the price as {@link #PRICE}. */
    public static final String JOIN = " join product_prices pp on pp.product_id = p.id ";

    /** The shopper's unit price, in paise. */
    public static final String PRICE = "pp.price_paise";
}
