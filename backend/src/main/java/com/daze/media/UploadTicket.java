package com.daze.media;

/** What the browser needs to post one file straight to Cloudinary: the address, the key and a signature over the rest. */
public record UploadTicket(String uploadUrl, String apiKey, long timestamp, String folder, String allowedFormats, String signature,
        long maxBytes, MediaKind kind) {}
