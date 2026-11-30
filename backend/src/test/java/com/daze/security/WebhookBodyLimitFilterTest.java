package com.daze.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class WebhookBodyLimitFilterTest {

    private final WebhookBodyLimitFilter filter = new WebhookBodyLimitFilter(new ProblemWriter(JsonMapper.builder().build()), 1024);

    @Test
    void declaredOversizedBodyIs413WithoutReading() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/webhooks/delhivery/x");
        req.setContent(new byte[2048]);
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<Boolean> reached = new AtomicReference<>(false);
        filter.doFilter(req, res, (r, s) -> reached.set(true));
        assertThat(res.getStatus()).isEqualTo(413);
        assertThat(reached.get()).isFalse();
    }

    @Test
    void undeclaredLengthIsCappedWhileReading() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/webhooks/delhivery/x") {
            @Override
            public long getContentLengthLong() {
                return -1; // chunked: no length up front
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
        req.setContent(new byte[4096]);
        AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
        filter.doFilter(req, new MockHttpServletResponse(), (r, s) -> seen.set((HttpServletRequest) r));
        assertThatThrownBy(() -> seen.get().getInputStream().readAllBytes()).isInstanceOf(IOException.class);
    }

    @Test
    void smallBodyPassesThrough() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/webhooks/razorpay");
        req.setContent("{\"ok\":true}".getBytes());
        AtomicReference<byte[]> body = new AtomicReference<>();
        filter.doFilter(req, new MockHttpServletResponse(), (r, s) -> body.set(r.getInputStream().readAllBytes()));
        assertThat(new String(body.get())).isEqualTo("{\"ok\":true}");
    }
}
