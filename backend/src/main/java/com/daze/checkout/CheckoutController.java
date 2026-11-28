package com.daze.checkout;

import com.daze.checkout.dto.CheckoutQuote;
import com.daze.checkout.dto.CheckoutSession;
import com.daze.checkout.dto.PlaceOrderRequest;
import com.daze.checkout.dto.QuoteRequest;
import com.daze.payment.PaymentConfirmation;
import com.daze.payment.PaymentService;
import com.daze.payment.VerifyPaymentRequest;
import com.daze.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account/checkout")
class CheckoutController {

    private final CheckoutService checkout;
    private final PaymentService payments;

    CheckoutController(CheckoutService checkout, PaymentService payments) {
        this.checkout = checkout;
        this.payments = payments;
    }

    @PostMapping("/{number}/verify")
    PaymentConfirmation verify(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number,
            @Valid @RequestBody VerifyPaymentRequest req) {
        return payments.verifyCheckout(me.id(), number, req);
    }

    @PostMapping("/quote")
    CheckoutQuote quote(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody QuoteRequest req) {
        return checkout.quote(me.id(), req);
    }

    @PostMapping
    CheckoutSession place(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody PlaceOrderRequest req) {
        return checkout.placeOrder(me.id(), req);
    }

    @GetMapping("/{number}/session")
    CheckoutSession session(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number) {
        return checkout.session(me.id(), number);
    }
}
