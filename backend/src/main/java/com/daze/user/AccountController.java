package com.daze.user;

import com.daze.common.UnauthorizedException;
import com.daze.security.AuthenticatedUser;
import com.daze.security.SessionLogin;
import com.daze.user.dto.DeleteAccountRequest;
import com.daze.user.dto.ProfileRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
class AccountController {

    private final UserRepository users;
    private final AccountService accounts;
    private final SessionLogin sessionLogin;

    AccountController(UserRepository users, AccountService accounts, SessionLogin sessionLogin) {
        this.users = users;
        this.accounts = accounts;
        this.sessionLogin = sessionLogin;
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return users.findById(principal.id()).map(MeResponse::of).orElseThrow(UnauthorizedException::new);
    }

    @PutMapping("/profile")
    MeResponse updateProfile(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody ProfileRequest req) {
        return MeResponse.of(accounts.updateProfile(principal.id(), req.fullName(), req.phone()));
    }

    @DeleteMapping
    ResponseEntity<Void> deleteAccount(@AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody DeleteAccountRequest req, HttpServletRequest request) {
        accounts.deleteAccount(principal.id(), req.password());
        sessionLogin.logout(request);
        return ResponseEntity.noContent().build();
    }
}
