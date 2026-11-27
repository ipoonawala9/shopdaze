package com.daze.common;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Cleans free text (names, address lines): Unicode NFC, control and invisible formatting
 * characters removed (except ZWJ/ZWNJ, which Indic scripts and emoji need), whitespace collapsed.
 */
public final class TextSanitizer {

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\u200C\\u200D]]");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private TextSanitizer() {}

    public static String cleanName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
        s = INVISIBLE.matcher(s).replaceAll("");
        return SPACES.matcher(s.strip()).replaceAll(" ");
    }

    private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");

    /** Removes control characters (including NUL, which Postgres text can't store). */
    public static String stripControl(String raw) {
        return raw == null ? null : CONTROL.matcher(raw).replaceAll("");
    }

    /** Email as stored and compared: no control characters, trimmed, lowercase. */
    public static String normaliseEmail(String raw) {
        return raw == null ? null : stripControl(raw).strip().toLowerCase(java.util.Locale.ROOT);
    }

    /** Cleans and checks length in code points; throws a 400 naming the field. */
    public static String cleanRequired(String raw, String field, int max) {
        String s = cleanName(raw);
        if (s.isEmpty() || s.codePointCount(0, s.length()) > max) {
            throw new BadRequestException(field + " must be 1–" + max + " characters");
        }
        return s;
    }

    /** Like {@link #cleanRequired} but empty input becomes null. */
    public static String cleanOptional(String raw, String field, int max) {
        String s = cleanName(raw);
        if (s.isEmpty()) {
            return null;
        }
        if (s.codePointCount(0, s.length()) > max) {
            throw new BadRequestException(field + " must be at most " + max + " characters");
        }
        return s;
    }
}
