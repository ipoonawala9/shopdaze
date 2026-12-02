package com.daze.admin.content.dto;

import com.daze.settings.SettingsService.Stamped;
import com.daze.settings.ShippingSettings;
import java.time.Instant;

/** The shipping settings for the admin's form, with the version a save must send back as {@code expectedUpdatedAt}. */
public record AdminShipping(long standardFeePaise, long expressFeePaise, Long freeShippingThresholdPaise, long markupPaise,
        String originPincode, String pickupLocation, String returnAddress, int packageLengthCm, int packageBreadthCm,
        int packageHeightCm, Instant updatedAt) {

    public static AdminShipping of(Stamped<ShippingSettings> s) {
        ShippingSettings v = s.value();
        return new AdminShipping(v.standardFeePaise(), v.expressFeePaise(), v.freeShippingThresholdPaise(), v.markupPaise(),
                v.originPincode(), v.pickupLocation(), v.returnAddress(), v.packageLengthCm(), v.packageBreadthCm(),
                v.packageHeightCm(), s.updatedAt());
    }
}
