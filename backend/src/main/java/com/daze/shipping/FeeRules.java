package com.daze.shipping;

import com.daze.settings.ShippingSettings;

/** The shop's pricing on top of a base delivery fee (live or flat): markup, and free standard above a threshold. */
public final class FeeRules {

    private FeeRules() {}

    public static long apply(ShippingMethod method, long basePaise, long subtotalPaise, ShippingSettings s) {
        if (method == ShippingMethod.STANDARD && s.freeShippingThresholdPaise() != null && subtotalPaise >= s.freeShippingThresholdPaise()) {
            return 0;
        }
        return basePaise + s.markupPaise();
    }
}
