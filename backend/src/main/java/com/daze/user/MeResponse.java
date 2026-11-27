package com.daze.user;

import java.util.UUID;

/** What the storefront may know about the signed-in user. Never add secrets here. */
public record MeResponse(UUID id, String email, String fullName, String phone, boolean emailVerified) {

    public static MeResponse of(User u) {
        return new MeResponse(u.getId(), u.getEmail(), u.getFullName(), u.getPhone(), u.getEmailVerifiedAt() != null);
    }
}
