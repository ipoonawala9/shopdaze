package com.daze.cart.dto;

import java.util.List;

public record CartView(List<CartLineView> lines, long subtotal, int count, boolean checkoutReady) {}
