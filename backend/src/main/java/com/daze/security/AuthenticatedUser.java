package com.daze.security;

import com.daze.user.Role;
import java.io.Serializable;
import java.util.UUID;
import org.springframework.security.core.AuthenticatedPrincipal;

/** The principal stored in the session. Its name is the user id, so email changes don't orphan sessions. */
public record AuthenticatedUser(UUID id, String email, Role role) implements AuthenticatedPrincipal, Serializable {

    @Override
    public String getName() {
        return id.toString();
    }
}
