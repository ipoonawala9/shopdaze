package com.daze.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** Places real orders through the API for tests that need one. */
public final class Checkouts {

    private Checkouts() {}

    public record Placed(String number, String razorpayOrderId, long amount) {}

    public static Placed place(TestClient c, JsonMapper json, String slug, String size, int qty) throws Exception {
        return place(c, json, slug, size, qty, null);
    }

    public static Placed place(TestClient c, JsonMapper json, String slug, String size, int qty, String packagingName) throws Exception {
        c.put("/api/account/cart", Map.of("items", List.of(Map.of("slug", slug, "size", size, "qty", qty)))).andExpect(status().isOk());
        Map<String, Object> body = new HashMap<>();
        body.put("idempotencyKey", UUID.randomUUID().toString());
        body.put("address", Fixtures.addressBody());
        body.put("shippingMethod", "STANDARD");
        if (packagingName != null) body.put("packagingName", packagingName);
        String res = c.post("/api/account/checkout", body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var node = json.readTree(res);
        return new Placed(node.get("orderNumber").asString(), node.get("razorpayOrderId").asString(), node.get("amount").asLong());
    }

    /** Completes payment the way the browser does after Razorpay succeeds (signed with the test key secret). */
    public static void pay(TestClient c, Placed placed) throws Exception {
        String paymentId = "pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        String signature = com.daze.payment.RazorpaySignatures.sign(placed.razorpayOrderId() + "|" + paymentId, "test_key_secret");
        c.post("/api/account/checkout/" + placed.number() + "/verify", Map.of("razorpayOrderId", placed.razorpayOrderId(),
                "razorpayPaymentId", paymentId, "razorpaySignature", signature)).andExpect(status().isOk());
    }

    public static String email(TestClient c, JsonMapper json) throws Exception {
        return json.readTree(c.get("/api/account/me").andReturn().getResponse().getContentAsString()).get("email").asString();
    }
}
