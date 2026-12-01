package com.daze.storefront;

/** Tells the storefront its cached catalogue pages are out of date. Never call it inside a database transaction. */
public interface StorefrontRevalidator {

    void revalidate(String tag);
}
