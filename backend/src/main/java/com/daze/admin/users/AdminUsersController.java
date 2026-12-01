package com.daze.admin.users;

import com.daze.admin.auth.StepUp;
import com.daze.admin.auth.dto.EnrolFinish;
import com.daze.admin.users.dto.AdminList;
import com.daze.admin.users.dto.InviteRequest;
import com.daze.admin.users.dto.PendingInvite;
import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin accounts and invites, and one's own recovery codes. Every write needs a step-up from the last 5 minutes. */
@RestController
@RequestMapping("/api/admin")
class AdminUsersController {

    private final AdminUsersService admins;
    private final StepUp stepUp;

    AdminUsersController(AdminUsersService admins, StepUp stepUp) {
        this.admins = admins;
        this.stepUp = stepUp;
    }

    @GetMapping("/admins")
    AdminList list() {
        return admins.list();
    }

    @PostMapping("/admins/invites")
    ResponseEntity<PendingInvite> invite(@AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody InviteRequest req,
            HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        return ResponseEntity.status(HttpStatus.CREATED).body(admins.invite(me.id(), req.email()));
    }

    @DeleteMapping("/admins/invites/{id}")
    ResponseEntity<Void> revokeInvite(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id,
            HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        admins.revokeInvite(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admins/{id}/revoke")
    ResponseEntity<Void> revoke(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id,
            HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        admins.revoke(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admins/{id}/reset-2fa")
    ResponseEntity<Void> reset2fa(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id,
            HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        admins.reset2fa(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/recovery-codes")
    EnrolFinish regenerateRecoveryCodes(@AuthenticationPrincipal AuthenticatedUser me, HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        return admins.regenerateRecoveryCodes(me.id());
    }
}
