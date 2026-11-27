package com.daze.user;

import com.daze.common.UnauthorizedException;
import com.daze.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
class AccountController {

    private final UserRepository users;

    AccountController(UserRepository users) {
        this.users = users;
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return users.findById(principal.id()).map(MeResponse::of).orElseThrow(UnauthorizedException::new);
    }
}
