package com.chemlab.db;

/** Small SQL helpers shared by the DAOs. */
public final class Sql {

    /** Escape character used with {@code LIKE ? ESCAPE '!'}. */
    public static final String LIKE_ESCAPE = "!";

    private Sql() {
    }

    /**
     * Turns free text into a contains-pattern, escaping the LIKE wildcards so a
     * search for "%" or "_" looks for those characters instead of matching everything.
     */
    public static String likePattern(String search) {
        String value = search == null ? "" : search.trim();
        StringBuilder pattern = new StringBuilder(value.length() + 2);
        pattern.append('%');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '!' || c == '%' || c == '_') {
                pattern.append('!');
            }
            pattern.append(c);
        }
        return pattern.append('%').toString();
    }
}
