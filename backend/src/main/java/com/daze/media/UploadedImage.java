package com.daze.media;

/** What the browser forwards from Cloudinary's upload response; the server checks the signature before trusting it. */
public record UploadedImage(String publicId, long version, String format, String signature) {}
