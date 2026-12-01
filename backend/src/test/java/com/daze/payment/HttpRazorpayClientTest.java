package com.daze.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.daze.common.PaymentsUnavailableException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpRazorpayClientTest {

    private static final RazorpayProperties KEYS = new RazorpayProperties("rzp_test_dummy", "test_key_secret", "test_webhook_secret");

    @Test
    void createOrderPostsAmountInPaiseWithBasicAuth() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String auth = "Basic " + Base64.getEncoder().encodeToString("rzp_test_dummy:test_key_secret".getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo("https://api.razorpay.com/v1/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", auth))
                .andExpect(jsonPath("$.amount").value(254800))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.receipt").value("DZ-10001"))
                .andExpect(jsonPath("$.notes.order_number").value("DZ-10001"))
                .andRespond(withSuccess("{\"id\":\"order_ABC\",\"amount\":254800,\"status\":\"created\"}", MediaType.APPLICATION_JSON));
        var ref = new HttpRazorpayClient(builder, KEYS).createOrder(254800, "DZ-10001", Map.of("order_number", "DZ-10001"));
        assertThat(ref.id()).isEqualTo("order_ABC");
        assertThat(ref.amountPaise()).isEqualTo(254800);
        server.verify();
    }

    @Test
    void refundPostsToPaymentRefund() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.razorpay.com/v1/payments/pay_XYZ/refund"))
                .andExpect(jsonPath("$.amount").value(264700))
                .andRespond(withSuccess("{\"id\":\"rfnd_1\"}", MediaType.APPLICATION_JSON));
        assertThat(new HttpRazorpayClient(builder, KEYS).refund("pay_XYZ", 264700, "sold out").id()).isEqualTo("rfnd_1");
    }

    @Test
    void serverErrorBecomesPaymentsUnavailable() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.razorpay.com/v1/orders")).andRespond(withServerError());
        assertThatThrownBy(() -> new HttpRazorpayClient(builder, KEYS).createOrder(100, "DZ-1", Map.of()))
                .isInstanceOf(PaymentsUnavailableException.class);
    }

    @Test
    void refundRefusedWith4xxCarriesRazorpaysDescription() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String desc = "The refund amount provided is greater than amount captured\\n" + "x".repeat(300); // JSON-escaped line break
        server.expect(requestTo("https://api.razorpay.com/v1/payments/pay_XYZ/refund"))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"BAD_REQUEST_ERROR\",\"description\":\"" + desc + "\"}}"));
        assertThatThrownBy(() -> new HttpRazorpayClient(builder, KEYS).refund("pay_XYZ", 999999, "too much"))
                .isInstanceOf(RazorpayRejectedException.class)
                .isInstanceOf(PaymentsUnavailableException.class)
                .satisfies(e -> {
                    assertThat(e.getMessage()).startsWith("The refund amount provided is greater than amount captured x");
                    assertThat(e.getMessage()).hasSize(200).doesNotContain("\n");
                    assertThat(((RazorpayRejectedException) e).status().value()).isEqualTo(422);
                });
    }

    @Test
    void refundRefusedWithoutReadableBodyStillRejected() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.razorpay.com/v1/payments/pay_XYZ/refund")).andRespond(withBadRequest().body("<html>nope</html>"));
        assertThatThrownBy(() -> new HttpRazorpayClient(builder, KEYS).refund("pay_XYZ", 100, "x"))
                .isInstanceOf(RazorpayRejectedException.class).hasMessage("razorpay refused the refund");
    }

    @Test
    void refundServerErrorIsNotARejection() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.razorpay.com/v1/payments/pay_XYZ/refund")).andRespond(withServerError());
        assertThatThrownBy(() -> new HttpRazorpayClient(builder, KEYS).refund("pay_XYZ", 100, "x"))
                .isInstanceOf(PaymentsUnavailableException.class).isNotInstanceOf(RazorpayRejectedException.class);
    }

    @Test
    void createOrder4xxIsStillPaymentsUnavailable() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.razorpay.com/v1/orders")).andRespond(withBadRequest()
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"description\":\"bad amount\"}}"));
        assertThatThrownBy(() -> new HttpRazorpayClient(builder, KEYS).createOrder(100, "DZ-1", Map.of()))
                .isInstanceOf(PaymentsUnavailableException.class).isNotInstanceOf(RazorpayRejectedException.class)
                .hasMessage("payments are temporarily unavailable — please try again shortly");
    }

    @Test
    void blankKeysMeanPaymentsUnavailable() {
        assertThatThrownBy(() -> new HttpRazorpayClient(RestClient.builder(), new RazorpayProperties("", "", "")).createOrder(100, "DZ-1", Map.of()))
                .isInstanceOf(PaymentsUnavailableException.class);
    }
}
