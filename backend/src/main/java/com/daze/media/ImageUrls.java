package com.daze.media;

import java.util.regex.Pattern;

/**
 * Which image addresses the shop accepts: a path on its own site, or an image or video on its own Cloudinary account. Anything
 * else (other hosts, protocol-relative links, scripts, data URLs) is refused.
 */
public final class ImageUrls {

    private static final Pattern LOCAL = Pattern.compile("^/[A-Za-z0-9/_.-]+$");
    private static final Pattern CLOUD_NAME = Pattern.compile("^[A-Za-z0-9_-]+$");
    private static final Pattern CLOUD_REST = Pattern.compile("^[A-Za-z0-9/_.,%~-]+$");
    private static final int MAX_LENGTH = 500;

    private ImageUrls() {}

    /** @param cloudName the shop's Cloudinary cloud name; blank means only local paths are accepted */
    public static boolean allowed(String url, String cloudName) {
        if (url == null || url.isEmpty() || url.length() > MAX_LENGTH) {
            return false;
        }
        if (url.startsWith("/")) {
            return !url.startsWith("//") && !url.contains("..") && LOCAL.matcher(url).matches();
        }
        if (cloudName == null || cloudName.isBlank() || !CLOUD_NAME.matcher(cloudName).matches()) {
            return false;
        }
        for (String type : new String[] {"image", "video"}) {
            String prefix = "https://res.cloudinary.com/" + cloudName + "/" + type + "/upload/";
            if (url.startsWith(prefix)) {
                return !url.contains("..") && CLOUD_REST.matcher(url.substring(prefix.length())).matches();
            }
        }
        return false;
    }
}
