package com.daze.payment;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Razorpay's server-to-server notifications. Authenticated only by the HMAC signature over the raw
 * body (no session, CSRF or proxy secret). Each event id is processed at most once; a failure answers
 * 500 so Razorpay retries.
 */
@RestController
class RazorpayWebhookController {

    private static final Logger log = LoggerFactory.getLogger(RazorpayWebhookController.class);
    private static final int MAX_BODY = 64 * 1024;

    private final PaymentService payments;
    private final RazorpayProperties keys;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    RazorpayWebhookController(PaymentService payments, RazorpayProperties keys, JdbcClient jdbc, JsonMapper json) {
        this.payments = payments;
        this.keys = keys;
        this.jdbc = jdbc;
        this.json = json;
    }

    @PostMapping("/api/webhooks/razorpay")
    ResponseEntity<Void> receive(@RequestBody byte[] body,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventIdHeader) {
        if (body.length > MAX_BODY) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        if (!RazorpaySignatures.webhookValid(body, signature, keys.webhookSecret())) {
            log.warn("rejected razorpay webhook with an invalid signature");
            return ResponseEntity.badRequest().build();
        }
        JsonNode root = json.readTree(body);
        String event = root.path("event").asString("");
        String eventId = eventIdHeader != null && !eventIdHeader.isBlank() ? eventIdHeader.strip() : "body-" + sha256(body);
        jdbc.sql("insert into webhook_events (event_id, event) values (:id, :event) on conflict (event_id) do nothing")
                .param("id", eventId).param("event", event).update();
        boolean processed = jdbc.sql("select processed_at is not null from webhook_events where event_id = :id")
                .param("id", eventId).query(Boolean.class).single();
        if (processed) {
            return ResponseEntity.ok().build();
        }

        JsonNode payment = root.path("payload").path("payment").path("entity");
        try {
            handle(event, payment);
        } catch (RefundPendingException e) {
            log.warn("{}; answering 500 so Razorpay redelivers", e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
        jdbc.sql("update webhook_events set processed_at = now() where event_id = :id").param("id", eventId).update();
        return ResponseEntity.ok().build();
    }

    private void handle(String event, JsonNode payment) {
        switch (event) {
            case "payment.captured", "order.paid" -> {
                Optional<UUID> order = payments.orderIdForRazorpayOrder(payment.path("order_id").asString(""));
                if (order.isPresent()) {
                    payments.confirm(order.get(), payment.path("id").asString(), payment.path("amount").asLong(), PaymentService.Source.WEBHOOK);
                } else {
                    log.warn("razorpay {} for an unknown order; ignored", event);
                }
            }
            case "payment.failed" -> payments.orderIdForRazorpayOrder(payment.path("order_id").asString(""))
                    .ifPresent(order -> payments.recordFailed(order, payment.path("id").asString(), payment.path("amount").asLong()));
            default -> { /* events we don't act on */ }
        }
    }

    private static String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
