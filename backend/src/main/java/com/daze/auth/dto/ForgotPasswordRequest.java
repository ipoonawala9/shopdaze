package com.daze.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 254) String email) {

    public ForgotPasswordRequest {
        email = com.daze.common.TextSanitizer.normaliseEmail(email);
    }
}
