package com.daze.media;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Cloudinary settings under {@code daze.cloudinary.*}. Photo uploads are off until the cloud name, API key and API secret
 * are all set. {@code uploadUrl} is where the browser posts the file; blank means Cloudinary's own endpoint.
 */
@ConfigurationProperties("daze.cloudinary")
public record CloudinaryProperties(@DefaultValue("") String cloudName, @DefaultValue("") String apiKey,
        @DefaultValue("") String apiSecret, @DefaultValue("") String uploadUrl) {

    public CloudinaryProperties {
        cloudName = cloudName == null ? "" : cloudName.strip();
        apiKey = apiKey == null ? "" : apiKey.strip();
        apiSecret = apiSecret == null ? "" : apiSecret.strip();
        uploadUrl = uploadUrl == null ? "" : uploadUrl.strip();
    }

    public boolean configured() {
        return !cloudName.isEmpty() && !apiKey.isEmpty() && !apiSecret.isEmpty();
    }

    /** The configured address, or Cloudinary's image upload endpoint for this cloud. */
    @Override
    public String uploadUrl() {
        return uploadUrl.isEmpty() ? "https://api.cloudinary.com/v1_1/" + cloudName + "/image/upload" : uploadUrl;
    }

    /** Where videos are posted: the configured address with {@code /image/upload} swapped for {@code /video/upload}. */
    public String videoUploadUrl() {
        if (uploadUrl.isEmpty()) {
            return "https://api.cloudinary.com/v1_1/" + cloudName + "/video/upload";
        }
        return uploadUrl.endsWith("/image/upload") ? uploadUrl.substring(0, uploadUrl.length() - "/image/upload".length()) + "/video/upload" : uploadUrl;
    }

    /** Never prints the secret. */
    @Override
    public String toString() {
        return "CloudinaryProperties[cloudName=" + cloudName + ", configured=" + configured() + "]";
    }
}
