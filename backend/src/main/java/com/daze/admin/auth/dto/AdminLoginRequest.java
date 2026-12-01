package com.daze.admin.auth.dto;

import com.daze.common.TextSanitizer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Same bounds as the customer login, so oversized input never reaches the password hasher. */
public record AdminLoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {

    public AdminLoginRequest {
        email = TextSanitizer.normaliseEmail(email);
    }
}
