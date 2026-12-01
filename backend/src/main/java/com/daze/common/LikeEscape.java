package com.daze.common;

/** Builds a safe {@code %q%} pattern for {@code ilike :q escape '\'}. */
public final class LikeEscape {

    private static final int MAX = 100;

    private LikeEscape() {}

    public static String contains(String q) {
        return "%" + escaped(q) + "%";
    }

    /** A safe {@code q%} pattern (prefix match). */
    public static String startsWith(String q) {
        return escaped(q) + "%";
    }

    private static String escaped(String q) {
        String s = q == null ? "" : q.trim();
        if (s.length() > MAX) {
            s = s.substring(0, MAX);
        }
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
