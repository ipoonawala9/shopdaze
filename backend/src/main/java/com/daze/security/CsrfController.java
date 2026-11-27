package com.daze.security;

import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the storefront obtain the XSRF-TOKEN cookie before its first state-changing request. */
@RestController
class CsrfController {

    @GetMapping("/api/csrf")
    ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken(); // forces the deferred token to be saved as a cookie
        return ResponseEntity.noContent().build();
    }
}
