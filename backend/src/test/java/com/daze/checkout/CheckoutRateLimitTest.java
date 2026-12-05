package com.daze.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.support.TestClient;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** One address can't flood checkout; the requests before the limit may fail validation, that's fine. */
class CheckoutRateLimitTest extends ApiTestSupport {

    private void limitedAfter(int allowed, String path) throws Exception {
        TestClient c = signedIn();
        for (int i = 0; i < allowed; i++) {
            int status = c.post(path, Map.of()).andReturn().getResponse().getStatus();
            assertThat(status).as("request %d to %s", i + 1, path).isNotEqualTo(429);
        }
        var res = c.post(path, Map.of()).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getHeader("Retry-After")).isNotBlank();
    }

    @Test
    void creatingOrdersIsLimited() throws Exception {
        limitedAfter(20, "/api/account/checkout");
    }

    @Test
    void quotesAreLimited() throws Exception {
        limitedAfter(30, "/api/account/checkout/quote");
    }

    @Test
    void verifyingPaymentsIsLimited() throws Exception {
        limitedAfter(20, "/api/account/checkout/DZ-NOPE/verify");
    }
}
