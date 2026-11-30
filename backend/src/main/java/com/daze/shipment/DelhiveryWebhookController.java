package com.daze.shipment;

import com.daze.shipping.DelhiveryClient;
import com.daze.shipping.DelhiveryProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delhivery's scan push. Only a nudge: the payload tells us which waybills changed, and their status
 * is re-fetched from Delhivery's tracking API, so a forged or garbled push can't fake a delivery.
 * Authenticated by a secret token in the path (no session, CSRF or proxy secret).
 */
@RestController
class DelhiveryWebhookController {

    private static final int MAX_BODY = 64 * 1024;
    private static final int MAX_WAYBILLS = 25;
    private static final Set<String> WAYBILL_FIELDS = Set.of("AWB", "awb", "waybill", "Waybill");

    private final DelhiveryClient delhivery;
    private final ShipmentTracker tracker;
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final DelhiveryProperties props;

    DelhiveryWebhookController(DelhiveryClient delhivery, ShipmentTracker tracker, JdbcClient jdbc, JsonMapper json, DelhiveryProperties props) {
        this.delhivery = delhivery;
        this.tracker = tracker;
        this.jdbc = jdbc;
        this.json = json;
        this.props = props;
    }

    @PostMapping("/api/webhooks/delhivery/{token}")
    ResponseEntity<Map<String, Boolean>> receive(@PathVariable String token, @RequestBody byte[] body) {
        String expected = props.webhookToken();
        if (expected == null || expected.isBlank() || token == null
                || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (body.length > MAX_BODY) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Set<String> found = new LinkedHashSet<>();
        collect(root, found);
        if (!found.isEmpty()) {
            List<String> known = jdbc.sql("select waybill from shipments where waybill in (:w)").param("w", List.copyOf(found))
                    .query(String.class).list();
            if (!known.isEmpty()) {
                // A ShippingUnavailableException here answers 503, so Delhivery retries the push.
                delhivery.track(known).forEach(tracker::apply);
            }
        }
        return ResponseEntity.ok(Map.of("ok", true));
    }

    private static void collect(JsonNode node, Set<String> out) {
        if (out.size() >= MAX_WAYBILLS || node == null) return;
        if (node.isObject()) {
            for (var entry : node.properties()) {
                if (out.size() >= MAX_WAYBILLS) return;
                JsonNode value = entry.getValue();
                if (WAYBILL_FIELDS.contains(entry.getKey()) && value.isString() && !value.asString().isBlank()) {
                    out.add(value.asString().strip());
                } else {
                    collect(value, out);
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) collect(child, out);
        }
    }
}
