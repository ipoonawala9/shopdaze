package com.daze.admin.customers.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminCustomerProfile(UUID id, String fullName, String email, String phone, String status, boolean verified, Instant createdAt,
        int orderCount, long spentPaise) {}
