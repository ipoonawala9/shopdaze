package com.daze.inventory;

import java.util.List;

/** One or more sizes can't cover the requested quantities. Maps to 409 with the shortfalls listed. */
public class OutOfStockException extends RuntimeException {

    private final List<StockShortfall> shortfalls;

    public OutOfStockException(List<StockShortfall> shortfalls) {
        super("some sizes just sold out");
        this.shortfalls = List.copyOf(shortfalls);
    }

    public List<StockShortfall> shortfalls() {
        return shortfalls;
    }
}
