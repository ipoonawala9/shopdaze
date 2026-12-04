package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.PairingView;
import com.daze.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/products/{id}/pairings")
class PairingAdminController {

    record PairingsForm(List<UUID> productIds) {}

    private final PairingAdminService pairings;

    PairingAdminController(PairingAdminService pairings) {
        this.pairings = pairings;
    }

    @GetMapping
    List<PairingView> list(@PathVariable UUID id) {
        return pairings.list(id);
    }

    @PutMapping
    List<PairingView> replace(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody PairingsForm form) {
        return pairings.replace(me.id(), id, form.productIds());
    }
}
