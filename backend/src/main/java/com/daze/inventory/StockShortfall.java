package com.daze.inventory;

public record StockShortfall(String slug, String size, int requested, int available) {}
