package com.daze.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {

    public LoginRequest {
        email = com.daze.common.TextSanitizer.normaliseEmail(email);
    }
}
