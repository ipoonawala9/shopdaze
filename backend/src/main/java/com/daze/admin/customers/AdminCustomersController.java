package com.daze.admin.customers;

import com.daze.admin.customers.dto.AdminCustomerDetail;
import com.daze.admin.customers.dto.AdminCustomerProfile;
import com.daze.admin.customers.dto.AdminCustomerRow;
import com.daze.admin.customers.dto.DisableRequest;
import com.daze.common.PageResult;
import com.daze.security.AuthenticatedUser;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/customers")
class AdminCustomersController {

    private final AdminCustomersService customers;

    AdminCustomersController(AdminCustomersService customers) {
        this.customers = customers;
    }

    @GetMapping
    PageResult<AdminCustomerRow> search(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page) {
        return customers.search(q, page);
    }

    @GetMapping("/{id}")
    AdminCustomerDetail view(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id) {
        return customers.view(me.id(), id);
    }

    @PostMapping("/{id}/disable")
    AdminCustomerProfile disable(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody DisableRequest body) {
        return customers.disable(me.id(), id, body.reason());
    }

    @PostMapping("/{id}/enable")
    AdminCustomerProfile enable(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id) {
        return customers.enable(me.id(), id);
    }
}
