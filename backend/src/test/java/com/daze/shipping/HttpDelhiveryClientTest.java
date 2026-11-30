package com.daze.shipping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class HttpDelhiveryClientTest {

    private static final String BASE = "https://staging-express.delhivery.com";
    private static final DelhiveryProperties PROPS = new DelhiveryProperties(BASE, "tok_test", "");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private HttpDelhiveryClient client(DelhiveryProperties props) {
        return new HttpDelhiveryClient(builder, props, JSON);
    }

    private static String fixture(String name) {
        try {
            return new ClassPathResource("delhivery/" + name).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static DelhiveryClient.ShipmentRequest shipment(ShippingMethod method) {
        return new DelhiveryClient.ShipmentRequest("DZ-10001", "Riya Sharma", "9284830809", "12, Rose Villa", "Hill Road",
                "Mumbai", "Maharashtra", "400050", "Avocado Set M x1", 127400, 1, 400, 30, 25, 5, method, "Daze Studio", "Dazé");
    }

    @Test
    void sendsTokenHeader() {
        server.expect(requestTo(BASE + "/c/api/pin-codes/json/?filter_codes=400050"))
                .andExpect(header("Authorization", "Token tok_test"))
                .andRespond(withSuccess(fixture("pincode-ok.json"), MediaType.APPLICATION_JSON));
        client(PROPS).serviceability("400050");
        server.verify();
    }

    @Test
    void serviceablePincode() {
        server.expect(requestTo(BASE + "/c/api/pin-codes/json/?filter_codes=400050"))
                .andRespond(withSuccess(fixture("pincode-ok.json"), MediaType.APPLICATION_JSON));
        var s = client(PROPS).serviceability("400050");
        assertThat(s).contains(new DelhiveryClient.Serviceability(true, false));
    }

    @Test
    void unlistedPincodeIsEmpty() {
        server.expect(requestTo(BASE + "/c/api/pin-codes/json/?filter_codes=400050"))
                .andRespond(withSuccess(fixture("pincode-empty.json"), MediaType.APPLICATION_JSON));
        assertThat(client(PROPS).serviceability("400050")).isEmpty();
    }

    @Test
    void embargoedPincode() {
        server.expect(requestTo(BASE + "/c/api/pin-codes/json/?filter_codes=400050"))
                .andRespond(withSuccess(fixture("pincode-embargo.json"), MediaType.APPLICATION_JSON));
        assertThat(client(PROPS).serviceability("400050")).contains(new DelhiveryClient.Serviceability(true, true));
    }

    @Test
    void chargesRoundUpToRupee() {
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("md", "S"))
                .andExpect(queryParam("ss", "Delivered"))
                .andExpect(queryParam("o_pin", "400001"))
                .andExpect(queryParam("d_pin", "400050"))
                .andExpect(queryParam("cgm", "800"))
                .andExpect(queryParam("pt", "Pre-paid"))
                .andRespond(withSuccess(fixture("charges.json"), MediaType.APPLICATION_JSON));
        assertThat(client(PROPS).chargesPaise(ShippingMethod.STANDARD, "400001", "400050", 800)).isEqualTo(10500);
        server.verify();
    }

    @Test
    void createReturnsWaybill() {
        server.expect(requestTo(BASE + "/api/cmu/create.json"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Token tok_test"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(request -> {
                    String body = ((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString();
                    assertThat(body).contains("format=json");
                    String data = URLDecoder.decode(body.substring(body.indexOf("data=") + 5).split("&")[0], StandardCharsets.UTF_8);
                    JsonNode json = JSON.readTree(data);
                    assertThat(json.path("shipments").get(0).path("order").asString()).isEqualTo("DZ-10001");
                    assertThat(json.path("shipments").get(0).path("payment_mode").asString()).isEqualTo("Prepaid");
                    assertThat(json.path("shipments").get(0).path("shipping_mode").asString()).isEqualTo("Express");
                    assertThat(json.path("pickup_location").path("name").asString()).isEqualTo("Daze Studio");
                })
                .andRespond(withSuccess(fixture("create-ok.json"), MediaType.APPLICATION_JSON));
        assertThat(client(PROPS).createShipment(shipment(ShippingMethod.EXPRESS))).isEqualTo("1234567890123");
        server.verify();
    }

    @Test
    void createRejectedThrows422() {
        server.expect(requestTo(BASE + "/api/cmu/create.json"))
                .andRespond(withSuccess(fixture("create-rejected.json"), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client(PROPS).createShipment(shipment(ShippingMethod.STANDARD)))
                .isInstanceOf(DelhiveryRejectedException.class)
                .hasMessageContaining("pincode not serviceable");
    }

    @Test
    void serverErrorIs503() {
        server.expect(requestTo(BASE + "/c/api/pin-codes/json/?filter_codes=400050")).andRespond(withServerError());
        assertThatThrownBy(() -> client(PROPS).serviceability("400050")).isInstanceOf(ShippingUnavailableException.class);
    }

    @Test
    void unconfiguredIs503WithoutCalling() {
        assertThatThrownBy(() -> client(new DelhiveryProperties(BASE, "", "")).serviceability("400050"))
                .isInstanceOf(ShippingUnavailableException.class);
        server.verify();
    }

    @Test
    void trackParsesStatusAndScans() {
        server.expect(requestTo(BASE + "/api/v1/packages/json/?waybill=1234567890123"))
                .andRespond(withSuccess(fixture("track.json"), MediaType.APPLICATION_JSON));
        List<DelhiveryClient.TrackingSnapshot> snaps = client(PROPS).track(List.of("1234567890123"));
        assertThat(snaps).hasSize(1);
        var s = snaps.getFirst();
        assertThat(s.waybill()).isEqualTo("1234567890123");
        assertThat(s.statusType()).isEqualTo("UD");
        assertThat(s.status()).isEqualTo("In Transit");
        assertThat(s.location()).isEqualTo("Mumbai_Hub (Maharashtra)");
        assertThat(s.statusAt()).isEqualTo(LocalDateTime.parse("2026-12-02T14:05:10.123").atZone(ZoneId.of("Asia/Kolkata")).toInstant());
        assertThat(s.scans()).hasSize(2);
        assertThat(s.scans().getFirst().status()).isEqualTo("Manifested");
    }

    @Test
    void labelFollowsPdfLink() {
        server.expect(requestTo(BASE + "/api/p/packing_slip?wbns=1234567890123&pdf=true"))
                .andRespond(withSuccess(fixture("packing-slip.json"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://s3.example.test/labels/1234567890123.pdf"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("%PDF-1.4 fake".getBytes(StandardCharsets.US_ASCII), MediaType.APPLICATION_PDF));
        byte[] pdf = client(PROPS).label("1234567890123");
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
        server.verify();
    }

    @Test
    void pickupReturnsId() {
        server.expect(requestTo(BASE + "/fm/request/new/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.pickup_date").value("2026-12-05"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.pickup_time").value("11:00:00"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.expected_package_count").value(3))
                .andRespond(withSuccess(fixture("pickup.json"), MediaType.APPLICATION_JSON));
        assertThat(client(PROPS).requestPickup("Daze Studio", java.time.LocalDate.parse("2026-12-05"), java.time.LocalTime.of(11, 0), 3))
                .isEqualTo("987654");
    }
}
