package com.daze.admin.catalog.dto;

import com.daze.media.UploadedImage;

/** A photo the browser has uploaded to Cloudinary, plus its description for screen readers. */
public record ImageAdd(UploadedImage image, String alt) {}
