package com.daze.shipping;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.settings.SettingsService;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.LiveShipping;
import com.daze.support.TestClient;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

class ShippingCheckApiTest extends ApiTestSupport {

    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;

    @BeforeEach
    void live() {
        LiveShipping.on(jdbc, settings, caches, delhivery);
    }

    @AfterEach
    void flat() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
    }

    @Test
    void serviceablePincodeListsOptions() throws Exception {
        client().get("/api/shipping/check?pincode=400050&slug=avocado-set")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pincode").value("400050"))
                .andExpect(jsonPath("$.serviceable").value(true))
                .andExpect(jsonPath("$.options.length()").value(2))
                .andExpect(jsonPath("$.options[0].method").value("STANDARD"))
                .andExpect(jsonPath("$.options[0].feePaise").value(9000))
                .andExpect(jsonPath("$.options[1].feePaise").value(18000));
    }

    @Test
    void undeliverableIsServiceableFalse() throws Exception {
        delhivery.serviceability = Optional.empty();
        client().get("/api/shipping/check?pincode=400050")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceable").value(false))
                .andExpect(jsonPath("$.options.length()").value(0));
    }

    @Test
    void badPincode400() throws Exception {
        client().get("/api/shipping/check?pincode=12345").andExpect(status().isBadRequest());
    }

    @Test
    void unknownSlug404() throws Exception {
        client().get("/api/shipping/check?pincode=400050&slug=no-such-thing").andExpect(status().isNotFound());
    }

    @Test
    void rateLimited() throws Exception {
        TestClient c = client();
        for (int i = 0; i < 20; i++) {
            c.get("/api/shipping/check?pincode=400050").andExpect(status().isOk());
        }
        c.get("/api/shipping/check?pincode=400050").andExpect(status().isTooManyRequests());
    }
}
