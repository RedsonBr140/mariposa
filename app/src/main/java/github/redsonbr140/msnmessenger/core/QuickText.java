package github.redsonbr140.msnmessenger.core;

import java.util.ArrayList;
import java.util.List;

/** A message the user saved, with a short name. If automatic, the name typed as a word is replaced with the text when sending. */
public final class QuickText {
    /** Punctuation that may stand before and after a word that is replaced. Anything else, as in "a.b/c", makes it part of something longer. */
    private static final String BEFORE = "\"'\u201c\u2018\u00bf\u00a1", AFTER = ".,!?:;)\"'\u2026\u201d\u2019\u3002\uff0c\uff01\uff1f";

    public final String name, text;
    public final boolean automatic;

    public QuickText(String name, String text, boolean automatic) { this.name = name; this.text = text; this.automatic = automatic; }

    /** Whether something typed can ever be equal to this name. */
    public static boolean isWord(String name) { return name.length() > 0 && !name.startsWith("/") && !name.matches("(?s).*\\s.*"); }

    /** null: nothing has been saved yet, so there is only the one that Messenger Plus! came with. */
    public static List<QuickText> read(String saved) {
        List<QuickText> out = new ArrayList<QuickText>();
        if (saved == null) { out.add(new QuickText("slap", "/me slaps (!N) with a large smelly tuna fish", false)); return out; }
        for (String line : saved.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length == 3) out.add(new QuickText(unescape(f[1]), unescape(f[2]), f[0].equals("1")));
        }
        return out;
    }

    public static String write(List<QuickText> all) {
        StringBuilder s = new StringBuilder();
        for (QuickText q : all) s.append(q.automatic ? "1\t" : "0\t").append(escape(q.name)).append('\t').append(escape(q.text)).append('\n');
        return s.toString();
    }

    private static String escape(String s) { return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t"); }

    private static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && ++i < s.length()) c = s.charAt(i) == 'n' ? '\n' : s.charAt(i) == 't' ? '\t' : s.charAt(i);
            out.append(c);
        }
        return out.toString();
    }

    /**
     * What a typed text asks for, after the automatic replacement. A quick text that is a command only takes the place of a whole
     * message, never of a word within one. What was put in is not looked at again, so quick texts cannot call each other.
     */
    public static ChatCommand resolve(String typed, List<QuickText> all) { return resolve(ChatCommand.parse(typed), all); }

    private static ChatCommand resolve(ChatCommand c, List<QuickText> all) {
        if (c.inner != null) return new ChatCommand(c.kind, c.argument, resolve(c.inner, all));
        if (c.kind == ChatCommand.Kind.TEXT) {
            QuickText whole = find(c.argument.trim(), all);
            if (whole != null) return ChatCommand.parse(whole.text);
        }
        if (c.kind != ChatCommand.Kind.TEXT && c.kind != ChatCommand.Kind.ME && c.kind != ChatCommand.Kind.NOICON) return c;
        return new ChatCommand(c.kind, replaceWords(c.argument, all), null);
    }

    private static QuickText find(String word, List<QuickText> all) {
        for (QuickText q : all) if (q.automatic && q.name.equalsIgnoreCase(word)) return q;
        return null;
    }

    private static String replaceWords(String text, List<QuickText> all) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int end = i;
            while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
            if (end == i) { out.append(text.charAt(i++)); continue; }
            out.append(replaceWord(text.substring(i, end), all));
            i = end;
        }
        return out.toString();
    }

    /** word: everything between two spaces. */
    private static String replaceWord(String word, List<QuickText> all) {
        for (int start = 0; start < word.length(); start++) {
            for (int end = word.length(); end > start; end--) {
                QuickText q = find(word.substring(start, end), all);
                ChatCommand c = q == null ? null : ChatCommand.parse(q.text);
                if (c != null && c.kind == ChatCommand.Kind.TEXT) return word.substring(0, start) + c.argument + word.substring(end);
                if (AFTER.indexOf(word.charAt(end - 1)) < 0) break;
            }
            if (BEFORE.indexOf(word.charAt(start)) < 0) break;
        }
        return word;
    }
}
