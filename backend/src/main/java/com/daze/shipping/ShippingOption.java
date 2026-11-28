package com.daze.shipping;

public record ShippingOption(ShippingMethod method, String label, long feePaise, String estimate) {}
