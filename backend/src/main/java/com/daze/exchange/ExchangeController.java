package com.daze.exchange;

import com.daze.exchange.dto.ExchangeRequestBody;
import com.daze.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ExchangeController {

    private final ExchangeService exchanges;

    ExchangeController(ExchangeService exchanges) {
        this.exchanges = exchanges;
    }

    @PostMapping("/api/account/orders/{number}/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    ExchangeView request(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number, @Valid @RequestBody ExchangeRequestBody body) {
        return exchanges.request(me.id(), number, body);
    }
}
