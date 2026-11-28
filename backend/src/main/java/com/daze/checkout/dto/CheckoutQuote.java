package com.daze.checkout.dto;

import com.daze.cart.dto.CartView;
import com.daze.shipping.ShippingMethod;
import com.daze.shipping.ShippingOption;
import java.util.List;

public record CheckoutQuote(CartView cart, List<ShippingOption> shippingOptions, ShippingMethod selectedMethod, long shippingFee,
        long total) {}
