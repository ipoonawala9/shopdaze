package com.daze.shipping;

import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Flat fees from site settings: the fallback whenever Delhivery live rates aren't available. The policy
 * promises 7–15 business days; express timing isn't promised.
 */
@Component
public class FlatRateShippingQuoter implements ShippingQuoter {

    private final SettingsService settings;

    public FlatRateShippingQuoter(SettingsService settings) {
        this.settings = settings;
    }

    @Override
    public List<ShippingOption> options(String pincode, long subtotalPaise, int weightGrams) {
        Pincodes.require(pincode);
        ShippingSettings s = settings.shipping();
        return List.of(
                standard(FeeRules.apply(ShippingMethod.STANDARD, s.standardFeePaise(), subtotalPaise, s)),
                express(FeeRules.apply(ShippingMethod.EXPRESS, s.expressFeePaise(), subtotalPaise, s)));
    }

    static ShippingOption standard(long fee) {
        return new ShippingOption(ShippingMethod.STANDARD, "standard", fee, "7–15 business days");
    }

    static ShippingOption express(long fee) {
        return new ShippingOption(ShippingMethod.EXPRESS, "express", fee, "faster delivery");
    }
}
