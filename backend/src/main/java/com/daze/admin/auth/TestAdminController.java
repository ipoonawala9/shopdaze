package com.daze.admin.auth;

import com.daze.common.BadRequestException;
import com.daze.common.TextSanitizer;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * End-to-end tests only (profile "e2e"): issues an admin invite without a signed-in admin or step-up, so a browser
 * test can enrol the first admin without reading an email. Never active in production.
 */
@Profile("e2e")
@RestController
public class TestAdminController {

    private final AdminTokenService tokens;

    public TestAdminController(AdminTokenService tokens) {
        this.tokens = tokens;
    }

    @PostMapping("/api/test/admin/invite")
    Map<String, String> invite(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        if (email == null || email.isBlank()) {
            throw new BadRequestException("email is required");
        }
        return Map.of("token", tokens.issue(AdminTokenService.INVITE, TextSanitizer.normaliseEmail(email), null, null));
    }
}
