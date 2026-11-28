package com.daze.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class RazorpaySignaturesTest {

    static String hmac(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void checkoutSignatureMatchesRazorpayFormula() throws Exception {
        String sig = hmac("order_ABC|pay_XYZ", "test_key_secret");
        assertThat(RazorpaySignatures.checkoutValid("order_ABC", "pay_XYZ", sig, "test_key_secret")).isTrue();
        String flipped = (sig.charAt(0) == 'a' ? "b" : "a") + sig.substring(1);
        assertThat(RazorpaySignatures.checkoutValid("order_ABC", "pay_XYZ", flipped, "test_key_secret")).isFalse();
        assertThat(RazorpaySignatures.checkoutValid("order_ABC", "pay_XYZ", null, "test_key_secret")).isFalse();
        assertThat(RazorpaySignatures.checkoutValid("order_ABC", "pay_XYZ", sig, "")).isFalse();
    }

    @Test
    void webhookSignatureOverRawBody() throws Exception {
        byte[] body = "{\"event\":\"payment.captured\"}".getBytes(StandardCharsets.UTF_8);
        String sig = hmac(new String(body, StandardCharsets.UTF_8), "test_webhook_secret");
        assertThat(RazorpaySignatures.webhookValid(body, sig, "test_webhook_secret")).isTrue();
        assertThat(RazorpaySignatures.webhookValid(body, sig, "other")).isFalse();
        assertThat(RazorpaySignatures.webhookValid(body, "", "test_webhook_secret")).isFalse();
    }
}
