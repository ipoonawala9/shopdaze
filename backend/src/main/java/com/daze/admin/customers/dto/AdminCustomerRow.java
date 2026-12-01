package com.daze.admin.customers.dto;

import java.time.Instant;
import java.util.UUID;

/** A customer in the admin list. {@code spentPaise} is paid sale totals minus succeeded refunds. */
public record AdminCustomerRow(UUID id, String fullName, String email, String status, boolean verified, Instant createdAt, int orderCount,
        long spentPaise) {}
