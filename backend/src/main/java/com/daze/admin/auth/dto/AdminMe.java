package com.daze.admin.auth.dto;

import java.util.UUID;

public record AdminMe(UUID id, String email, String fullName, int recoveryCodesLeft) {}
