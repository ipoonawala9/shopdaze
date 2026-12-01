package com.daze.admin.users.dto;

import com.daze.common.TextSanitizer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record InviteRequest(@NotBlank @Email @Size(max = 254) String email) {

    public InviteRequest {
        email = TextSanitizer.normaliseEmail(email);
    }
}
