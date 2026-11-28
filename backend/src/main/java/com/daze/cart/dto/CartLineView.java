package com.daze.cart.dto;

/** A priced bag line. {@code problem}: null, UNAVAILABLE, SOLD_OUT or ONLY_N_LEFT. */
public record CartLineView(String slug, String name, String size, String image, long unitPrice, long mrp, int qty,
        int available, String problem) {}
