package com.daze.admin.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code fullName} is used only for an invite. The password cap keeps oversized input away from the hasher. */
public record EnrolStartRequest(@NotBlank @Size(max = 100) String token, @Size(max = 200) String fullName,
        @NotBlank @Size(max = 128) String password) {}
