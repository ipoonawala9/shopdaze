package com.daze.admin.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A 6-digit authenticator code or a recovery code ({@code xxxxx-xxxxx}). */
public record CodeRequest(@NotBlank @Size(max = 32) String code) {}
