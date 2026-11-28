package com.daze.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

class TestPaymentControllerProfileTest extends ApiTestSupport {

    @Autowired ApplicationContext context;

    @Test
    void notRegisteredOutsideE2eProfile() {
        assertThat(context.getBeanNamesForType(TestPaymentController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(E2eRazorpayClient.class)).isEmpty();
    }
}
