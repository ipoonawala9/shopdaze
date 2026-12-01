package com.daze.admin.auth.dto;

import jakarta.validation.constraints.Size;

/** Exactly one of the two: the account password, or a 6-digit authenticator code. */
public record StepUpRequest(@Size(max = 128) String password, @Size(max = 32) String code) {}
