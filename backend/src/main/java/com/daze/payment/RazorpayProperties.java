package com.daze.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Razorpay credentials from env vars. Blank in local dev until the client's keys arrive. */
@ConfigurationProperties("daze.razorpay")
public record RazorpayProperties(@DefaultValue("") String keyId, @DefaultValue("") String keySecret,
        @DefaultValue("") String webhookSecret) {

    public boolean configured() {
        return !keyId.isBlank() && !keySecret.isBlank();
    }
}
