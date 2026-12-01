package com.daze.admin.catalog;

import com.daze.common.BadRequestException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Turns a name into a web link: lowercase letters and digits joined by single dashes, at most 60 characters. */
public final class Slugs {

    static final int MAX = 60;
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern OTHER = Pattern.compile("[^a-z0-9]+");

    private Slugs() {}

    public static String from(String name) {
        String s = name == null ? "" : MARKS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
        s = OTHER.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("-");
        s = trimDashes(s);
        if (s.length() > MAX) {
            s = trimDashes(s.substring(0, MAX));
        }
        if (s.isEmpty()) {
            throw new BadRequestException("add a name with some letters or numbers");
        }
        return s;
    }

    private static String trimDashes(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) == '-') start++;
        while (end > start && s.charAt(end - 1) == '-') end--;
        return s.substring(start, end);
    }
}
