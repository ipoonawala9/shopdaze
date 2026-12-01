package com.daze.admin.content.dto;

import com.daze.media.UploadedImage;

/** What the browser reports after a site upload. {@code folder} must be {@code site}; {@code kind} is IMAGE (default) or VIDEO. */
public record SiteUploadVerify(UploadedImage image, String folder, String kind) {}
