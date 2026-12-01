package com.daze.admin.auth;

import com.daze.admin.auth.dto.AdminLoginRequest;
import com.daze.admin.auth.dto.AdminMe;
import com.daze.admin.auth.dto.CodeRequest;
import com.daze.admin.auth.dto.EnrolFinish;
import com.daze.admin.auth.dto.EnrolFinishRequest;
import com.daze.admin.auth.dto.EnrolStart;
import com.daze.admin.auth.dto.EnrolStartRequest;
import com.daze.admin.auth.dto.StepUpRequest;
import com.daze.admin.auth.dto.TokenInfo;
import com.daze.admin.auth.dto.LoginStep;
import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin sign-in, emailed-link enrolment and step-up ({@code /api/admin/auth/**}, open to anyone; each checks what it
 * needs itself) and the first gated route, {@code /api/admin/me}.
 */
@RestController
@RequestMapping("/api/admin")
class AdminAuthController {

    private final AdminAuthService auth;
    private final EnrolmentService enrolment;

    AdminAuthController(AdminAuthService auth, EnrolmentService enrolment) {
        this.auth = auth;
        this.enrolment = enrolment;
    }

    @GetMapping("/auth/tokens/{token}")
    TokenInfo token(@PathVariable String token) {
        return enrolment.inspect(token);
    }

    @PostMapping("/auth/enrol/start")
    EnrolStart enrolStart(@Valid @RequestBody EnrolStartRequest req, HttpServletRequest request) {
        return enrolment.start(req.token(), req.fullName(), req.password(), request);
    }

    @PostMapping("/auth/enrol/finish")
    EnrolFinish enrolFinish(@Valid @RequestBody EnrolFinishRequest req, HttpServletRequest request,
            HttpServletResponse response) {
        return enrolment.finish(req.token(), req.code(), request, response);
    }

    @PostMapping("/auth/step-up")
    ResponseEntity<Void> stepUp(@Valid @RequestBody StepUpRequest req, HttpServletRequest request) {
        auth.stepUp(req.password(), req.code(), request);
        return ResponseEntity.noContent().build();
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
