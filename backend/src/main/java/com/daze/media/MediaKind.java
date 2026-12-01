package com.daze.media;

import java.util.List;

/** What kind of file an upload is: a photo or a short video. Each has its own Cloudinary endpoint, formats and size cap. */
public enum MediaKind {
    IMAGE("image", List.of("jpg", "jpeg", "png", "webp", "heic"), 10L * 1024 * 1024),
    VIDEO("video", List.of("mp4", "mov", "webm"), 100L * 1024 * 1024);

    private final String resourceType;
    private final List<String> formats;
    private final long maxBytes;

    MediaKind(String resourceType, List<String> formats, long maxBytes) {
        this.resourceType = resourceType;
        this.formats = formats;
        this.maxBytes = maxBytes;
    }

    /** Cloudinary's path segment: {@code image} or {@code video}. */
    public String resourceType() {
        return resourceType;
    }

    public List<String> formats() {
        return formats;
    }

    public long maxBytes() {
        return maxBytes;
    }
}
