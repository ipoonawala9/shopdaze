package com.daze.settings;

/**
 * Delivery pricing and Delhivery setup. Fees in paise; a null threshold means no free shipping. A null
 * origin pincode keeps checkout on the flat fees; a null pickup location blocks shipment creation.
 */
public record ShippingSettings(long standardFeePaise, long expressFeePaise, Long freeShippingThresholdPaise, long markupPaise,
        String originPincode, String pickupLocation, String returnAddress, int packageLengthCm, int packageBreadthCm,
        int packageHeightCm) {}
