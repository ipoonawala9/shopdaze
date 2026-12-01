package com.daze.admin.content.dto;

import java.time.Instant;

/** A page edit. {@code expectedUpdatedAt} is the {@code updatedAt} the admin opened; a newer one means someone else saved first. */
public record ContentEdit(String title, String bodyMarkdown, Instant expectedUpdatedAt) {}
