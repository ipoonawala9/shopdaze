package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

class TestAdminControllerProfileTest extends ApiTestSupport {

    @Autowired ApplicationContext context;

    @Test
    void notRegisteredOutsideE2eProfile() throws Exception {
        assertThat(context.getBeanNamesForType(TestAdminController.class)).isEmpty();
        client().post("/api/test/admin/invite", Map.of("email", "a@b.test")).andExpect(status().isNotFound());
    }
}
