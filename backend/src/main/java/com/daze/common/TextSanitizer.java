package com.daze.common;

import java.text.Normalizer;

/** Cleans free-text names: Unicode NFC, no control characters, single spaces, trimmed. */
public final class TextSanitizer {

    private TextSanitizer() {}

    public static String cleanName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
        s = s.replaceAll("\\p{Cc}|\\p{Cf}&&[^\\u200D]", "");
        s = s.replaceAll("[\\p{Cc}]", "");
        return s.strip().replaceAll("\\s+", " ");
    }
}
