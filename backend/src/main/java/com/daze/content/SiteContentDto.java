package com.daze.content;

import java.time.Instant;

public record SiteContentDto(String key, String title, String bodyMarkdown, Instant updatedAt) {}
