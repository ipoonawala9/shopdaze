package com.daze.admin.auth;

import com.daze.admin.auth.dto.AdminLoginRequest;
import com.daze.admin.auth.dto.AdminMe;
import com.daze.admin.auth.dto.CodeRequest;
import com.daze.admin.auth.dto.LoginStep;
import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin sign-in ({@code /api/admin/auth/**}, open to anyone) and the first gated route, {@code /api/admin/me}. */
@RestController
@RequestMapping("/api/admin")
class AdminAuthController {

    private final AdminAuthService auth;

    AdminAuthController(AdminAuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/auth/login")
    LoginStep login(@Valid @RequestBody AdminLoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        return auth.login(req.email(), req.password(), request, response);
    }

    @PostMapping("/auth/verify")
    AdminMe verify(@Valid @RequestBody CodeRequest req, HttpServletRequest request, HttpServletResponse response) {
        return auth.verify(req.code(), request, response);
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(HttpServletRequest request) {
        auth.logout(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    AdminMe me(@AuthenticationPrincipal AuthenticatedUser me) {
        return auth.me(me.id());
    }
}
