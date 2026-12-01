package com.daze.admin.catalog.dto;

import com.daze.media.UploadedImage;

/** A photo or video the browser has uploaded to Cloudinary, plus its description for screen readers. {@code kind} defaults to IMAGE. */
public record ImageAdd(UploadedImage image, String alt, String kind) {}
