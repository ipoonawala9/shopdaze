package com.daze.auth;

import com.daze.auth.dto.ForgotPasswordRequest;
import com.daze.auth.dto.LoginRequest;
import com.daze.auth.dto.ResetPasswordRequest;
import com.daze.auth.dto.SignupRequest;
import com.daze.auth.dto.TokenRequest;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.daze.security.AuthenticatedUser;
import com.daze.security.SessionLogin;
import com.daze.user.MeResponse;
import com.daze.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {

    private static final Map<String, String> FORGOT_RESPONSE =
            Map.of("message", "if an account exists for that email, we've sent a reset link");

    private final AuthService auth;
    private final AccountEmailService accountEmails;
    private final SessionLogin sessionLogin;

    AuthController(AuthService auth, AccountEmailService accountEmails, SessionLogin sessionLogin) {
        this.auth = auth;
        this.accountEmails = accountEmails;
        this.sessionLogin = sessionLogin;
    }

    @PostMapping("/signup")
    ResponseEntity<MeResponse> signup(@Valid @RequestBody SignupRequest req, HttpServletRequest request,
            HttpServletResponse response) {
        User user = auth.signup(req.email(), req.password(), req.fullName(), req.phone());
        sessionLogin.login(principal(user), request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(MeResponse.of(user));
    }

    @PostMapping("/login")
    MeResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        User user = auth.login(req.email(), req.password());
        sessionLogin.login(principal(user), request, response);
        return MeResponse.of(user);
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest request) {
        sessionLogin.logout(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/verify-email")
    ResponseEntity<Void> verifyEmail(@Valid @RequestBody TokenRequest req) {
        accountEmails.verifyEmail(req.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-verification")
    ResponseEntity<Void> resendVerification(@AuthenticationPrincipal AuthenticatedUser principal) {
        accountEmails.resendVerification(principal.id());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/forgot-password")
    ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req) {
        accountEmails.forgotPassword(req.email());
        return ResponseEntity.accepted().body(FORGOT_RESPONSE);
    }

    @PostMapping("/reset-password")
    ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        accountEmails.resetPassword(req.token(), req.password());
        return ResponseEntity.noContent().build();
    }

    private static AuthenticatedUser principal(User user) {
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole());
    }
}
