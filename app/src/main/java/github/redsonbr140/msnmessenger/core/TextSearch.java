package github.redsonbr140.msnmessenger.core;

import java.text.Normalizer;

/** Finds a text without regard to upper and lower case, in any alphabet. SQLite's LIKE does that for a to z only. */
public final class TextSearch {
    private final String wanted;

    /** Surrounding spaces do not count. */
    public TextSearch(String wanted) { this.wanted = fold(compose(wanted).trim()); }

    public boolean isEmpty() { return wanted.length() == 0; }

    public boolean matches(String text) { return !isEmpty() && text != null && fold(compose(text)).contains(wanted); }

    /** The part of the text around the first match, on one line. */
    public String excerpt(String text, int length) {
        String s = compose(text).replaceAll("\\s+", " ").trim();
        int at = Math.max(0, fold(s).indexOf(wanted));
        int start = s.length() <= length ? 0 : Math.max(0, Math.min(at - length / 4, s.length() - length)), end = Math.min(s.length(), start + length);
        if (start > 0 && Character.isLowSurrogate(s.charAt(start))) start++;
        if (end < s.length() && Character.isLowSurrogate(s.charAt(end))) end--;
        return (start > 0 ? "\u2026" : "") + s.substring(start, end) + (end < s.length() ? "\u2026" : "");
    }

    /** A letter with an accent may be stored as one character or as two. */
    private static String compose(String s) { return Normalizer.normalize(s, Normalizer.Form.NFC); }

    /** Character by character, so positions stay the same and the phone's language plays no part. */
    private static String fold(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) c[i] = Character.toLowerCase(Character.toUpperCase(c[i]));
        return new String(c);
    }
}
