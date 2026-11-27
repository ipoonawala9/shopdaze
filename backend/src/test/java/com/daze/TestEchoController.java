package com.daze;

import com.daze.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoint that echoes how the server resolved the client IP. */
@TestComponent
@RestController
class TestEchoController {

    private final ClientIpResolver ipResolver;

    TestEchoController(ClientIpResolver ipResolver) {
        this.ipResolver = ipResolver;
    }

    @GetMapping("/api/test-echo/ip")
    Map<String, String> ip(HttpServletRequest request) {
        return Map.of("ip", ipResolver.resolve(request));
    }
}
