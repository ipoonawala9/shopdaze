package com.daze.shipping;

import java.util.List;

/** Delivery options and fees for a destination. Plan 3 adds a Delhivery live-rate implementation. */
public interface ShippingQuoter {
    List<ShippingOption> options(String pincode, long subtotalPaise, int weightGrams);
}
