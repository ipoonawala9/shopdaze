package com.daze.shipping.dto;

import com.daze.shipping.ShippingOption;
import java.util.List;

/** The product page's "deliver to my pincode?" answer. */
public record DeliveryCheck(String pincode, boolean serviceable, List<ShippingOption> options) {}
