package com.daze.media;

/** Cloudinary calls the server makes itself. Never call inside a database transaction. */
public interface CloudinaryClient {

    /** Deletes an uploaded image. Best effort: failures are logged (without details) and never thrown. */
    void destroy(String publicId);
}
