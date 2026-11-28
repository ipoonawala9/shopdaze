package com.daze.checkout.dto;

import com.daze.shipping.ShippingMethod;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record QuoteRequest(UUID addressId, @Size(max = 6) String pincode, ShippingMethod shippingMethod) {}
