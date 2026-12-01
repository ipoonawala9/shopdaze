package com.daze.media;

/** Cloudinary calls the server makes itself. Never call inside a database transaction. */
public interface CloudinaryClient {

    /** Deletes an uploaded image. Best effort: failures are logged (without details) and never thrown. */
    void destroy(String publicId);

    /** Deletes an uploaded video (Cloudinary's {@code video/destroy}). Best effort, like {@link #destroy}. */
    void destroyVideo(String publicId);
}
