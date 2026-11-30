package com.daze.shipping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delhivery's B2C REST API. The paths and field names below are the commonly used ones; check them
 * against the developer portal (ucp.delhivery.com/developer-portal) when the token arrives, and keep
 * the fixtures in src/test/resources/delhivery in step.
 */
public class HttpDelhiveryClient implements DelhiveryClient {

    private static final Logger log = LoggerFactory.getLogger(HttpDelhiveryClient.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static final String PINCODES = "/c/api/pin-codes/json/";
    private static final String CHARGES = "/api/kinko/v1/invoice/charges/.json";
    private static final String CREATE = "/api/cmu/create.json";
    private static final String PACKING_SLIP = "/api/p/packing_slip";
    private static final String PICKUP = "/fm/request/new/";
    private static final String TRACK = "/api/v1/packages/json/";

    private final RestClient client;
    private final DelhiveryProperties props;
    private final JsonMapper json;

    public HttpDelhiveryClient(RestClient.Builder builder, DelhiveryProperties props, JsonMapper json) {
        this.client = builder.baseUrl(props.baseUrl()).build();
        this.props = props;
        this.json = json;
    }

    @Override
    public Optional<Serviceability> serviceability(String pincode) {
        JsonNode body = call("serviceability", () -> client.get()
                .uri(u -> u.path(PINCODES).queryParam("filter_codes", pincode).build())
                .header("Authorization", auth())
                .retrieve().body(JsonNode.class));
        JsonNode codes = body.path("delivery_codes");
        if (!codes.isArray()) {
            throw unexpected("serviceability");
        }
        if (codes.isEmpty()) {
            return Optional.empty();
        }
        JsonNode pin = codes.get(0).path("postal_code");
        boolean prepaid = "Y".equalsIgnoreCase(pin.path("pre_paid").asString(""));
        boolean embargoed = pin.path("remarks").asString("").toLowerCase(Locale.ROOT).contains("embargo");
        return Optional.of(new Serviceability(prepaid, embargoed));
    }

    @Override
    public long chargesPaise(ShippingMethod method, String originPincode, String destPincode, int weightGrams) {
        JsonNode body = call("charges", () -> client.get()
                .uri(u -> u.path(CHARGES)
                        .queryParam("md", method == ShippingMethod.EXPRESS ? "E" : "S")
                        .queryParam("ss", "Delivered")
                        .queryParam("d_pin", destPincode)
                        .queryParam("o_pin", originPincode)
                        .queryParam("cgm", weightGrams)
                        .queryParam("pt", "Pre-paid")
                        .build())
                .header("Authorization", auth())
                .retrieve().body(JsonNode.class));
        JsonNode first = body.isArray() && !body.isEmpty() ? body.get(0) : body;
        JsonNode total = first.path("total_amount");
        BigDecimal rupees;
        if (total.isNumber()) {
            rupees = total.decimalValue();
        } else if (total.isString()) {
            try {
                rupees = new BigDecimal(total.asString());
            } catch (NumberFormatException e) {
                throw unexpected("charges");
            }
        } else {
            throw unexpected("charges");
        }
        return rupees.setScale(0, RoundingMode.CEILING).longValueExact() * 100;
    }

    @Override
    public String createShipment(ShipmentRequest r) {
        Map<String, Object> shipment = new LinkedHashMap<>();
        shipment.put("name", r.name());
        shipment.put("add", r.line2() == null || r.line2().isBlank() ? r.line1() : r.line1() + ", " + r.line2());
        shipment.put("pin", r.pincode());
        shipment.put("city", r.city());
        shipment.put("state", r.state());
        shipment.put("country", "India");
        shipment.put("phone", r.phone());
        shipment.put("order", r.orderNumber());
        shipment.put("payment_mode", "Prepaid");
        shipment.put("products_desc", r.productsDesc());
        shipment.put("total_amount", BigDecimal.valueOf(r.declaredValuePaise(), 2));
        shipment.put("quantity", r.quantity());
        shipment.put("weight", r.weightGrams());
        shipment.put("shipment_length", r.lengthCm());
        shipment.put("shipment_width", r.breadthCm());
        shipment.put("shipment_height", r.heightCm());
        shipment.put("shipping_mode", r.method() == ShippingMethod.EXPRESS ? "Express" : "Surface");
        shipment.put("seller_name", r.sellerName());
        String data = json.writeValueAsString(Map.of("shipments", List.of(shipment), "pickup_location", Map.of("name", r.pickupLocation())));
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("format", "json");
        form.add("data", data);
        JsonNode body = call("create shipment", () -> client.post().uri(CREATE)
                .header("Authorization", auth())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve().body(JsonNode.class));
        JsonNode pkg = body.path("packages").path(0);
        String waybill = pkg.path("waybill").asString("");
        boolean ok = body.path("success").asBoolean(false) && "Success".equalsIgnoreCase(pkg.path("status").asString("")) && !waybill.isBlank();
        if (!ok) {
            List<String> remarks = new ArrayList<>();
            pkg.path("remarks").forEach(n -> {
                if (!n.asString("").isBlank()) remarks.add(n.asString());
            });
            if (remarks.isEmpty() && !body.path("rmk").asString("").isBlank()) {
                remarks.add(body.path("rmk").asString());
            }
            log.warn("delhivery create shipment rejected");
            throw new DelhiveryRejectedException(String.join("; ", remarks));
        }
        return waybill;
    }

    @Override
    public byte[] label(String waybill) {
        JsonNode body = call("packing slip", () -> client.get()
                .uri(u -> u.path(PACKING_SLIP).queryParam("wbns", waybill).queryParam("pdf", "true").build())
                .header("Authorization", auth())
                .retrieve().body(JsonNode.class));
        String link = body.path("packages").path(0).path("pdf_download_link").asString("");
        if (!link.startsWith("https://")) {
            throw unexpected("packing slip");
        }
        // The label lives on Delhivery's file storage: fetched without our token.
        return call("label pdf", () -> client.get().uri(URI.create(link)).retrieve().body(byte[].class));
    }

    @Override
    public String requestPickup(String pickupLocation, LocalDate date, LocalTime time, int expectedCount) {
        Map<String, Object> req = Map.of(
                "pickup_time", time.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")),
                "pickup_date", date.toString(),
                "pickup_location", pickupLocation,
                "expected_package_count", expectedCount);
        JsonNode body = call("pickup", () -> client.post().uri(PICKUP)
                .header("Authorization", auth())
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .retrieve().body(JsonNode.class));
        JsonNode id = body.path("pickup_id");
        if (id.isMissingNode() || id.isNull() || id.asString("").isBlank()) {
            throw unexpected("pickup");
        }
        return id.asString();
    }

    @Override
    public List<TrackingSnapshot> track(List<String> waybills) {
        if (waybills.isEmpty()) {
            return List.of();
        }
        if (waybills.size() > 25) {
            throw new IllegalArgumentException("at most 25 waybills per call");
        }
        JsonNode body = call("track", () -> client.get()
                .uri(u -> u.path(TRACK).queryParam("waybill", String.join(",", waybills)).build())
                .header("Authorization", auth())
                .retrieve().body(JsonNode.class));
        List<TrackingSnapshot> out = new ArrayList<>();
        for (JsonNode item : body.path("ShipmentData")) {
            JsonNode s = item.path("Shipment");
            String awb = s.path("AWB").asString("");
            if (awb.isBlank()) continue;
            JsonNode status = s.path("Status");
            List<TrackingEvent> scans = new ArrayList<>();
            for (JsonNode scan : s.path("Scans")) {
                JsonNode d = scan.path("ScanDetail");
                scans.add(new TrackingEvent(time(d.path("ScanDateTime").asString(null)), d.path("Scan").asString(""),
                        d.path("ScannedLocation").asString(""), d.path("Instructions").asString("")));
            }
            out.add(new TrackingSnapshot(awb, status.path("StatusType").asString(""), status.path("Status").asString(""),
                    time(status.path("StatusDateTime").asString(null)), status.path("StatusLocation").asString(""), scans));
        }
        return out;
    }

    private static Instant time(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDateTime.parse(raw).atZone(IST).toInstant();
        } catch (DateTimeParseException e) {
            try {
                return java.time.OffsetDateTime.parse(raw).toInstant();
            } catch (DateTimeParseException e2) {
                return null;
            }
        }
    }

    private <T> T call(String what, Supplier<T> request) {
        if (!props.configured()) {
            throw new ShippingUnavailableException();
        }
        try {
            T body = request.get();
            if (body == null) {
                throw unexpected(what);
            }
            return body;
        } catch (RestClientResponseException e) {
            log.error("delhivery {} failed: status {}", what, e.getStatusCode().value());
            throw new ShippingUnavailableException();
        } catch (RestClientException | JacksonException e) {
            log.error("delhivery {} failed: {}", what, e.getClass().getSimpleName());
            throw new ShippingUnavailableException();
        }
    }

    private static ShippingUnavailableException unexpected(String what) {
        log.error("delhivery {} returned an unexpected response", what);
        return new ShippingUnavailableException();
    }

    private String auth() {
        return "Token " + props.token();
    }
}
