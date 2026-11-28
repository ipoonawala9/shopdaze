package com.daze.payment;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Razorpay's HMAC-SHA256 signatures, compared in constant time. */
public final class RazorpaySignatures {

    private RazorpaySignatures() {}

    /** Checkout callback: HMAC of "orderId|paymentId" with the key secret. */
    public static boolean checkoutValid(String orderId, String paymentId, String signature, String keySecret) {
        if (blank(orderId) || blank(paymentId) || blank(signature) || blank(keySecret)) {
            return false;
        }
        return matches(hmac((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8), keySecret), signature);
    }

    /** Webhook: HMAC of the exact raw request body with the webhook secret. */
    public static boolean webhookValid(byte[] body, String signature, String webhookSecret) {
        if (body == null || blank(signature) || blank(webhookSecret)) {
            return false;
        }
        return matches(hmac(body, webhookSecret), signature);
    }

    /** For the e2e-only payment simulator and tests. */
    public static String sign(String data, String secret) {
        return hmac(data.getBytes(StandardCharsets.UTF_8), secret);
    }

    private static boolean matches(String expectedHex, String providedHex) {
        return MessageDigest.isEqual(expectedHex.getBytes(StandardCharsets.US_ASCII),
                providedHex.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    private static String hmac(byte[] data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
