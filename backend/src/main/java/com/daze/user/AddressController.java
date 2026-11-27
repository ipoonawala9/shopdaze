package com.daze.user;

import com.daze.common.NotFoundException;
import com.daze.security.AuthenticatedUser;
import com.daze.user.dto.AddressDto;
import com.daze.user.dto.AddressRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account/addresses")
class AddressController {

    private final AccountService accounts;

    AddressController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    List<AddressDto> list(@AuthenticationPrincipal AuthenticatedUser me) {
        return accounts.addresses(me.id());
    }

    @GetMapping("/{id}")
    AddressDto get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String id) {
        return accounts.address(me.id(), uuid(id));
    }

    @PostMapping
    ResponseEntity<AddressDto> create(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody AddressRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(accounts.createAddress(me.id(), req));
    }

    @PutMapping("/{id}")
    AddressDto update(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String id,
            @Valid @RequestBody AddressRequest req) {
        return accounts.updateAddress(me.id(), uuid(id), req);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String id) {
        accounts.deleteAddress(me.id(), uuid(id));
        return ResponseEntity.noContent().build();
    }

    /** A malformed id is just another address that doesn't exist. */
    private static UUID uuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw new NotFoundException();
        }
    }
}
