package com.daze.admin.content.dto;

import java.time.Instant;

/** One editable page in the admin's list. */
public record ContentRow(String key, String title, Instant updatedAt) {}
