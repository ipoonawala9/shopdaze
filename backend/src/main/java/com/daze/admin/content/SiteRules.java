package com.daze.admin.content;

import com.daze.admin.catalog.FormErrors;
import com.daze.common.TextSanitizer;
import com.daze.media.ImageUrls;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * Checks shared by the home page, categories and settings forms. Links must be paths on this site (no scheme, no
 * protocol-relative {@code //host} or {@code /\host}); pictures and videos must be site paths or uploads to the shop's own
 * Cloudinary account ({@link ImageUrls}).
 */
final class SiteRules {

    static final Pattern HREF = Pattern.compile("^/(?![/\\\\])[A-Za-z0-9\\-._~/?=&%#]*$");
    static final int HREF_MAX = 200;
    private static final Pattern CONTROL_EXCEPT_LINES = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");

    private SiteRules() {}

    /** One line of text, cleaned. Returns null when empty (and records an error when {@code min} > 0). */
    static String line(FormErrors.Collector errors, String field, String label, String raw, int min, int max) {
        String s = TextSanitizer.cleanName(raw);
        int n = s.codePointCount(0, s.length());
        if (n < min || n > max) {
            errors.add(field, min == 0 ? label + " can be at most " + max + " characters"
                    : label + " needs " + min + "–" + max + " characters");
        }
        return s.isEmpty() ? null : s;
    }

    /** Several lines (an address): each line cleaned, blank lines collapsed. Returns null when empty. */
    static String text(FormErrors.Collector errors, String field, String label, String raw, int max) {
        String normal = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n');
        String s = String.join("\n", Arrays.stream(normal.split("\n", -1)).map(TextSanitizer::cleanName).toList())
                .replaceAll("\n{2,}", "\n").strip();
        if (s.codePointCount(0, s.length()) > max) {
            errors.add(field, label + " can be at most " + max + " characters");
        }
        return s.isEmpty() ? null : s;
    }

    /** Markdown body: control characters removed (line breaks and tabs kept), Windows line ends normalised. */
    static String markdown(String raw) {
        String normal = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n');
        return CONTROL_EXCEPT_LINES.matcher(normal).replaceAll("").replaceAll("^\n+|\\s+$", "");
    }

    /** A link to a page on this site, trimmed. Returns null when invalid (and records an error). */
    static String href(FormErrors.Collector errors, String field, String raw) {
        String s = raw == null ? "" : raw.strip();
        if (s.isEmpty() || s.length() > HREF_MAX || !HREF.matcher(s).matches()) {
            errors.add(field, "use a link to a page on this site, starting with / (like /shop)");
            return null;
        }
        return s;
    }

    /**
     * A banner's media must be what the banner says it is: a VIDEO only from the shop's Cloudinary videos, an IMAGE from its
     * Cloudinary images or a path on this site. Skipped for a missing or already refused address, or an unknown kind.
     */
    static void mediaOfKind(FormErrors.Collector errors, String field, String url, String kind, String cloudName) {
        if (url == null) {
            return;
        }
        String uploads = "https://res.cloudinary.com/" + cloudName + "/";
        if (kind.equals("VIDEO") && !url.startsWith(uploads + "video/upload/")) {
            errors.add(field, "this banner is a video — upload a video here");
        } else if (kind.equals("IMAGE") && !url.startsWith("/") && !url.startsWith(uploads + "image/upload/")) {
            errors.add(field, "this banner is a photo — upload a photo here");
        }
    }

    /** A picture or video address. Blank is null (an error when required). */
    static String media(FormErrors.Collector errors, String field, String raw, boolean required, String cloudName) {
        String s = raw == null ? "" : raw.strip();
        if (s.isEmpty()) {
            if (required) {
                errors.add(field, "add a photo or video");
            }
            return null;
        }
        if (!ImageUrls.allowed(s, cloudName)) {
            errors.add(field, "use a photo or video uploaded here, or a path on this site");
            return null;
        }
        return s;
    }
}
