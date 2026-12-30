package github.redsonbr140.msnmessenger.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Messenger Plus! formatting: [b] [i] [u] [s], [c=colour] for text and [a=colour] for the background, with a second colour in
 * the closing tag for a gradient ([c=4]name[/c=12]), and the older codes that start with a middle dot (·#bold·# ·$4,1 ·0).
 * [N] ends all formatting: the codes after it do nothing.
 */
public final class PlusText {
    public static final int BOLD = 1, ITALIC = 2, UNDERLINE = 4, STRIKE = 8;

    /** Colours 0 to 67, as numbered by Messenger Plus!. */
    public static final int[] COLOURS = {
        0xffffff, 0x000000, 0x00007f, 0x009300, 0xff0000, 0x7f0000, 0x9c009c, 0xfc7f00, 0xffff00, 0x00fc00, 0x009393, 0x00ffff,
        0x0000fc, 0xff00ff, 0x7f7f7f, 0xd2d2d2, 0xe7e6e4, 0xcfcdd0, 0xffdea4, 0xffaeb9, 0xffa8ff, 0xb4b4fc, 0xbafbe5, 0xc1ffa3,
        0xfafda2, 0xb6b4b7, 0xa2a0a1, 0xf9c152, 0xff6d66, 0xff62ff, 0x6c6cff, 0x68ffc3, 0x8eff67, 0xf9ff57, 0x858482, 0x6e6d7b,
        0xffa01e, 0xf92611, 0xff20ff, 0x202bff, 0x1effa5, 0x60f913, 0xfff813, 0x5e6464, 0x4b494c, 0xd98812, 0xeb0505, 0xde00de,
        0x0000d3, 0x03cc88, 0x59d80d, 0xd4c804, 0x333335, 0x18171c, 0x944e00, 0x9b0008, 0x980299, 0x01038c, 0x01885f, 0x389600,
        0x9a9e15, 0x473400, 0x4d0000, 0x5f0162, 0x000047, 0x06502f, 0x1c5300, 0x544d05,
    };
    private static final String[] NAMES = { "white", "black", "marine", "green", "red", "brown", "purple", "orange", "yellow", "lime",
        "teal", "aqua", "blue", "pink", "gray", "silver" };

    private static final char DOT = '\u00b7';
    private static final String COLOUR = "#[0-9a-f]{6}|[0-9]{1,2}";
    private static final Pattern CODE = Pattern.compile("\\[(/?)([biusac])(?:=([#0-9a-z]{1,10}))?\\]"
            + "|" + DOT + "(?:([#&@'0])|\\$(" + COLOUR + ")?(?:,(" + COLOUR + "))?)|\\[(n)\\]", Pattern.CASE_INSENSITIVE);

    /** The text without codes. */
    public final String text;
    /** One entry per character: BOLD and the others, or-ed. */
    public final int[] style;
    /** One entry per character: 0xffrrggbb, or 0 for the usual colour. */
    public final int[] colour, background;

    /** A stretch of text under one code. kind is b, i, u, s, c or a. */
    private static final class Run {
        final char kind;
        final boolean dotted;
        final int start, from;
        int end = -1, to;
        Run(char kind, boolean dotted, int start, int from) { this.kind = kind; this.dotted = dotted; this.start = start; this.from = from; to = from; }
    }

    /** limit: where [N] was, or the length of the text. */
    private PlusText(String text, List<Run> runs, int limit) {
        this.text = text;
        style = new int[text.length()];
        colour = new int[text.length()];
        background = new int[text.length()];
        // In the order they were opened, so that the innermost code wins.
        for (Run r : runs) {
            int end = r.end < 0 ? limit : Math.min(r.end, limit);
            if (r.start >= end) continue;
            if (r.kind != 'c' && r.kind != 'a') {
                int bit = r.kind == 'b' ? BOLD : r.kind == 'i' ? ITALIC : r.kind == 'u' ? UNDERLINE : STRIKE;
                for (int i = r.start; i < end; i++) style[i] |= bit;
                continue;
            }
            int[] target = r.kind == 'c' ? colour : background;
            int steps = text.codePointCount(r.start, end) - 1;
            for (int i = r.start, step = 0; i < end; step++) {
                int next = i + Character.charCount(text.codePointAt(i)), value = 0xff000000 | mix(r.from, r.to, step, steps);
                while (i < next) target[i++] = value;
            }
        }
    }

    /** A name or personal message. A code that is never closed counts to the end, because long names get cut off. */
    public static PlusText name(String text) { return parse(text, false); }

    /** A chat message. A tag that is never closed stays text, so that "a[i]" can be written. */
    public static PlusText message(String text) { return parse(text, true); }

    public static String plainName(String text) { return name(text).text; }
    public static String plainMessage(String text) { return Outgoing.withoutMarks(message(text).text); }

    /** The text with its codes made to appear as text, here and in Messenger Plus!. */
    public static String literal(String text) { return Outgoing.broken(CODE, text); }

    private static PlusText parse(String in, boolean needsClosing) {
        List<Run> runs = new ArrayList<Run>();
        if (in.indexOf('[') < 0 && in.indexOf(DOT) < 0) return new PlusText(in, runs, in.length());
        String lower = in.toLowerCase(Locale.US);
        StringBuilder out = new StringBuilder();
        Matcher m = CODE.matcher(in);
        int copied = 0, limit = -1;
        while (m.find()) {
            out.append(in, copied, m.start());
            copied = m.end();
            if (m.group(7) != null) {
                // In a message it only counts where there is something to end, so that "a[n]" can be written.
                boolean ends = !needsClosing || limit >= 0;
                for (Run r : runs) ends |= r.end < 0;
                if (!ends) out.append(m.group()); else if (limit < 0) limit = out.length();
                continue;
            }
            boolean known = m.group(2) == null ? dotted(m, runs, out.length())
                    : tag(m, runs, out.length(), needsClosing ? lower : null);
            if (!known) out.append(m.group());
        }
        out.append(in, copied, in.length());
        return new PlusText(out.toString(), runs, limit < 0 ? out.length() : limit);
    }

    /** message: the whole text in lower case if the tag must be closed later in it, else null. */
    private static boolean tag(Matcher m, List<Run> runs, int at, String message) {
        char kind = Character.toLowerCase(m.group(2).charAt(0));
        boolean coloured = kind == 'c' || kind == 'a';
        String value = m.group(3);
        int number = value == null ? -1 : colour(value);
        if (value != null && (!coloured || number < 0)) return false;
        if (m.group(1).length() > 0) {
            Run open = last(runs, kind, false);
            if (open == null) return message == null;
            open.end = at;
            if (value != null) open.to = number;
            return true;
        }
        if (coloured && value == null) return false;
        if (message != null && message.indexOf("[/" + kind + "]", m.end()) < 0 && !(coloured && message.indexOf("[/" + kind + "=", m.end()) >= 0)) return false;
        runs.add(new Run(kind, false, at, number));
        return true;
    }

    private static boolean dotted(Matcher m, List<Run> runs, int at) {
        String toggle = m.group(4), text = m.group(5), back = m.group(6);
        if (toggle != null) {
            if (toggle.equals("0")) {
                for (Run r : runs) if (r.end < 0) r.end = at;
                return true;
            }
            char kind = "bius".charAt("#&@'".indexOf(toggle));
            Run open = last(runs, kind, true);
            if (open != null) open.end = at; else runs.add(new Run(kind, true, at, 0));
            return true;
        }
        int c = text == null ? -1 : colour(text), a = back == null ? -1 : colour(back);
        if (c < 0 && a < 0) return false;
        if (c >= 0) switchTo('c', c, runs, at);
        if (a >= 0) switchTo('a', a, runs, at);
        return true;
    }

    private static void switchTo(char kind, int colour, List<Run> runs, int at) {
        Run open = last(runs, kind, true);
        if (open != null) open.end = at;
        runs.add(new Run(kind, true, at, colour));
    }

    private static Run last(List<Run> runs, char kind, boolean dotted) {
        for (int i = runs.size() - 1; i >= 0; i--) {
            Run r = runs.get(i);
            if (r.end < 0 && r.kind == kind && r.dotted == dotted) return r;
        }
        return null;
    }

    /** 0xrrggbb, or -1 if it is not a colour. */
    private static int colour(String s) {
        if (s.matches("#[0-9a-fA-F]{6}")) return Integer.parseInt(s.substring(1), 16);
        if (s.matches("[0-9]{1,2}")) return Integer.parseInt(s) < COLOURS.length ? COLOURS[Integer.parseInt(s)] : -1;
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equalsIgnoreCase(s)) return COLOURS[i];
        return -1;
    }

    private static int mix(int from, int to, int step, int steps) {
        if (from == to || steps <= 0) return from;
        int result = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int a = from >> shift & 255, b = to >> shift & 255;
            result |= (a + (b - a) * step / steps) << shift;
        }
        return result;
    }
}
