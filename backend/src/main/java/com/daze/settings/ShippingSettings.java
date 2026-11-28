package com.daze.settings;

/** Delivery pricing. Fees in paise; a null threshold means no free shipping. */
public record ShippingSettings(long standardFeePaise, long expressFeePaise, Long freeShippingThresholdPaise, long markupPaise) {}
