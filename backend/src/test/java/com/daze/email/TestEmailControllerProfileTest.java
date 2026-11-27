package com.daze.email;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

class TestEmailControllerProfileTest extends ApiTestSupport {

    @Autowired ApplicationContext context;

    @Test
    void notRegisteredOutsideE2eProfile() {
        assertThat(context.getBeanNamesForType(TestEmailController.class)).isEmpty();
    }
}
