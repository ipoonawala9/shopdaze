package com.daze.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SignupRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Size(max = 128) String password,
        @NotBlank @Size(max = 200) String fullName,
        @Size(max = 24) String phone) {

    public SignupRequest {
        email = com.daze.common.TextSanitizer.normaliseEmail(email);
    }
}
