package com.daze.email;

import java.util.List;

/** Everything an order email shows. Amounts in paise. */
public record OrderEmailData(String to, String firstName, String orderNumber, String packagingName, List<Line> lines,
        long subtotal, long shipping, long total, String addressBlock, String orderUrl) {

    public record Line(String name, String size, int qty, long lineTotal) {}
}
