package com.daze.admin.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EnrolFinishRequest(@NotBlank @Size(max = 100) String token, @NotBlank @Size(max = 32) String code) {}
