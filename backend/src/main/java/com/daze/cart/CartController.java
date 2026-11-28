package com.daze.cart;

import com.daze.cart.dto.CartView;
import com.daze.cart.dto.ReplaceCartRequest;
import com.daze.security.AuthenticatedUser;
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
@RequestMapping("/api/account/cart")
class CartController {

    private final CartService carts;

    CartController(CartService carts) {
        this.carts = carts;
    }

    @GetMapping
    CartView get(@AuthenticationPrincipal AuthenticatedUser me) {
        return carts.get(me.id());
    }

    @PutMapping
    CartView replace(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody ReplaceCartRequest req) {
        return carts.replace(me.id(), req.items());
    }

    @DeleteMapping
    ResponseEntity<Void> clear(@AuthenticationPrincipal AuthenticatedUser me) {
        carts.clear(me.id());
        return ResponseEntity.noContent().build();
    }
}
