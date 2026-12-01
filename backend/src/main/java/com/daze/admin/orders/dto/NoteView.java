package com.daze.admin.orders.dto;

import java.time.Instant;

public record NoteView(String authorName, String body, Instant createdAt) {}
