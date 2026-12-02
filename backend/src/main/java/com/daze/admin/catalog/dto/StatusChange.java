package com.daze.admin.catalog.dto;

import java.time.Instant;

/** {@code expectedUpdatedAt}: the product's {@code updatedAt} as the admin sees it; 409 if it has changed since. */
public record StatusChange(String status, Instant expectedUpdatedAt) {}
