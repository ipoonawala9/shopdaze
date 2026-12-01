package com.daze.admin.catalog;

import com.daze.common.TextSanitizer;
import java.util.Arrays;

/** Text cleaning and length checks for admin forms; problems go to the collector so every field is reported at once. */
final class Fields {

    private Fields() {}

    /** One line of text (runs of spaces collapsed). Returns "" when empty and optional. */
    static String line(FormErrors.Collector errors, String field, String raw, int min, int max) {
        String s = TextSanitizer.cleanName(raw);
        int n = s.codePointCount(0, s.length());
        if (n < min || n > max) {
            errors.add(field, min == 0 ? field + " must be at most " + max + " characters"
                    : field + " must be " + min + "–" + max + " characters");
        }
        return s;
    }

    /** Several lines: each line cleaned, blank lines kept as paragraph breaks (never more than one in a row). */
    static String text(FormErrors.Collector errors, String field, String raw, int max) {
        String normal = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n');
        String s = String.join("\n", Arrays.stream(normal.split("\n", -1)).map(TextSanitizer::cleanName).toList())
                .replaceAll("\n{3,}", "\n\n").strip();
        if (s.codePointCount(0, s.length()) > max) {
            errors.add(field, field + " must be at most " + max + " characters");
        }
        return s;
    }
}
