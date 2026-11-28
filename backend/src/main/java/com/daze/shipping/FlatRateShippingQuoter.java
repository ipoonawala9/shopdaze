package com.daze.shipping;

import com.daze.common.BadRequestException;
import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Flat fees from site settings. The policy promises 7–15 business days; express timing isn't promised. */
@Primary
@Component
public class FlatRateShippingQuoter implements ShippingQuoter {

    private static final Pattern PINCODE = Pattern.compile("^[1-9]\\d{5}$");
    private final SettingsService settings;

    public FlatRateShippingQuoter(SettingsService settings) {
        this.settings = settings;
    }

    @Override
    public List<ShippingOption> options(String pincode, long subtotalPaise, int weightGrams) {
        if (pincode == null || !PINCODE.matcher(pincode).matches()) {
            throw new BadRequestException("enter a valid 6-digit pincode");
        }
        ShippingSettings s = settings.shipping();
        boolean freeStandard = s.freeShippingThresholdPaise() != null && subtotalPaise >= s.freeShippingThresholdPaise();
        long standard = freeStandard ? 0 : s.standardFeePaise() + s.markupPaise();
        long express = s.expressFeePaise() + s.markupPaise();
        return List.of(
                new ShippingOption(ShippingMethod.STANDARD, "standard", standard, "7–15 business days"),
                new ShippingOption(ShippingMethod.EXPRESS, "express", express, "faster delivery"));
    }
}
