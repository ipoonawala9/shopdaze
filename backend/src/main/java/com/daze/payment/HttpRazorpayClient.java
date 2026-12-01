package com.daze.payment;

import com.daze.common.PaymentsUnavailableException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Razorpay Orders and Refunds over REST with basic auth (key id : key secret). */
public class HttpRazorpayClient implements RazorpayClient {

    private static final Logger log = LoggerFactory.getLogger(HttpRazorpayClient.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record OrderResponse(String id, long amount) {}

    private record RefundResponse(String id) {}

    private final RestClient client;
    private final RazorpayProperties keys;

    public HttpRazorpayClient(RestClient.Builder builder, RazorpayProperties keys) {
        this.client = builder.baseUrl("https://api.razorpay.com/v1").build();
        this.keys = keys;
    }

    @Override
    public RazorpayOrderRef createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        OrderResponse res = call("create order", () -> client.post().uri("/orders")
                .header("Authorization", basicAuth())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt, "notes", notes))
                .retrieve().body(OrderResponse.class));
        return new RazorpayOrderRef(res.id(), res.amount());
    }

    /**
     * A 4xx means Razorpay refused the refund and made none: that surfaces as {@link RazorpayRejectedException} with
     * Razorpay's description. Anything else (5xx, timeout, unreadable answer) leaves it unknown whether a refund was made,
     * and stays a plain {@link PaymentsUnavailableException}. A 408 is a timeout, so it is treated as unknown too.
     */
    @Override
    public RazorpayRefundRef refund(String paymentId, long amountPaise, String reason) {
        RefundResponse res = call("refund", () -> {
            try {
                return client.post().uri("/payments/{id}/refund", paymentId)
                        .header("Authorization", basicAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("amount", amountPaise, "notes", Map.of("reason", reason)))
                        .retrieve().body(RefundResponse.class);
            } catch (RestClientResponseException e) {
                int code = e.getStatusCode().value();
                if (e.getStatusCode().is4xxClientError() && code != 408) {
                    log.error("razorpay refund refused: status {}", code);
                    throw new RazorpayRejectedException(description(e.getResponseBodyAsString()));
                }
                throw e;
            }
        });
        return new RazorpayRefundRef(res.id());
    }

    /** Razorpay's {@code error.description}, or null when the body isn't Razorpay's error JSON. */
    private static String description(String body) {
        try {
            JsonNode d = JSON.readTree(body == null ? "" : body).path("error").path("description");
            return d.isString() ? d.asString() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private <T> T call(String what, java.util.function.Supplier<T> request) {
        if (!keys.configured()) {
            log.warn("razorpay {} skipped: keys not configured", what);
            throw new PaymentsUnavailableException();
        }
        try {
            T body = request.get();
            if (body == null) {
                throw new PaymentsUnavailableException();
            }
            return body;
        } catch (RestClientResponseException e) {
            log.error("razorpay {} failed: status {}", what, e.getStatusCode().value());
            throw new PaymentsUnavailableException();
        } catch (RestClientException e) {
            log.error("razorpay {} failed: {}", what, e.getClass().getSimpleName());
            throw new PaymentsUnavailableException();
        }
    }

    private String basicAuth() {
        String pair = keys.keyId() + ":" + keys.keySecret();
        return "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8));
    }
}
