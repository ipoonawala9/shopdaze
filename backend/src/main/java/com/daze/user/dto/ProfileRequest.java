package com.daze.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ProfileRequest(@NotNull @Size(max = 200) String fullName, @Size(max = 20) String phone) {}
