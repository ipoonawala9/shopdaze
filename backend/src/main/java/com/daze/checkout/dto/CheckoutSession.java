package com.daze.checkout.dto;

import java.time.Instant;

/** What the browser needs to open Razorpay Checkout. Contains the public key id, never a secret. */
public record CheckoutSession(String orderNumber, String razorpayOrderId, long amount, String currency, String keyId,
        String businessName, Prefill prefill, Instant expiresAt) {

    public record Prefill(String name, String email, String contact) {}
}
