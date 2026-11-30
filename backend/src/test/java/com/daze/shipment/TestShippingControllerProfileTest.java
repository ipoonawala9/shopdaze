package com.daze.shipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.shipping.E2eDelhiveryClient;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

class TestShippingControllerProfileTest extends ApiTestSupport {

    @Autowired ApplicationContext context;

    @Test
    void notRegisteredOutsideE2eProfile() throws Exception {
        assertThat(context.getBeanNamesForType(TestShippingController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(E2eDelhiveryClient.class)).isEmpty();
        assertThat(context.containsBean("e2eStockReset")).isFalse();
        client().post("/api/test/orders/DZ-10001/ship", Map.of()).andExpect(status().isNotFound());
    }
}
