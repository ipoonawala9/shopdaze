package com.daze.admin.content.dto;

import com.daze.settings.ShippingSettings;
import java.time.Instant;

/** A shipping settings edit. {@code expectedUpdatedAt} is the {@code updatedAt} the admin opened. */
public record ShippingForm(long standardFeePaise, long expressFeePaise, Long freeShippingThresholdPaise, long markupPaise,
        String originPincode, String pickupLocation, String returnAddress, int packageLengthCm, int packageBreadthCm,
        int packageHeightCm, Instant expectedUpdatedAt) {

    public ShippingSettings settings() {
        return new ShippingSettings(standardFeePaise, expressFeePaise, freeShippingThresholdPaise, markupPaise, originPincode,
                pickupLocation, returnAddress, packageLengthCm, packageBreadthCm, packageHeightCm);
    }
}
