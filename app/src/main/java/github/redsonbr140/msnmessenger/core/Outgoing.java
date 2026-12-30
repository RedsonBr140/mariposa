package github.redsonbr140.msnmessenger.core;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns what the user wrote into what is sent. Tags such as (!N) are replaced once, so a tag inside a contact's name stays text.
 *
 * MSN has no way to say "no emoticons" or "no formatting". Instead an invisible character (a zero-width space) goes into each code,
 * so that no client recognises it. Emoticons and PlusText take it out again when showing a message.
 */
public final class Outgoing {
    /** The tags, in upper case. */
    public static final String TIME = "T", DATE = "D", NAME = "N", MAIL = "M", MESSAGE = "PSM", MY_NAME = "NP", MY_MESSAGE = "MYPSM";

    private static final char MARK = '\u200b';
    /** How the codes start that are broken with a mark. */
    private static final String STARTS = "[\u00b7(:;8|*^+<";
    private static final Pattern TAG = Pattern.compile("\\(!([A-Z]+)\\)", Pattern.CASE_INSENSITIVE);
    /** The emoticons of MSN clients, more than this app draws. */
    private static final Pattern ICON = Pattern.compile("\\((?:[a-z0-9]{1,3}|[^\\s\\w()\\[\\]]{1,2})\\)|:-?[()dpos@$|*#\\[<>]|:'\\(|:\\^\\)|;-?\\)|8o\\||8-[|)]|\\+o\\(|<:?o\\)|\\|-\\)|\\*-\\)|\\^o\\)"
            + "|\\*(?:red\\+u|unicef|wwf|oxfam|one|care|mssoc|help|hsus|bgca|sierra|acs|mod|naf)", Pattern.CASE_INSENSITIVE);
    /** A web address with a path, where codes are not drawn anyway and a mark would break the link. Ends as android.util.Patterns has it. */
    private static final Pattern LINK = Pattern.compile("(?:https?://)?[\\w-]+(?:\\.[\\w-]+)+(?::\\d{1,5})?/[\\w;/?:@&=#~.+!*'(),%-]*(?:\\b|$)", Pattern.CASE_INSENSITIVE);

    private Outgoing() { }

    /** The text of a command for which isMessage() is true. values: what to put for each tag. */
    public static String text(ChatCommand command, Map<String, String> values) {
        switch (command.kind) {
            case TEXT: return expand(command.argument, values);
            case ME: return "* " + values.get(MY_NAME) + " " + expand(command.argument, values);
            case NOICON: return noIcons(expand(command.argument, values));
            case PLAIN: return PlusText.literal(command.argument);
            default: throw new IllegalArgumentException(command.kind.name());
        }
    }

    /** Unknown tags stay as they are. */
    static String expand(String text, Map<String, String> values) {
        Matcher m = TAG.matcher(text);
        StringBuilder out = new StringBuilder();
        int copied = 0;
        while (m.find()) {
            String value = values.get(m.group(1).toUpperCase(Locale.US));
            out.append(text, copied, m.start()).append(value == null ? m.group() : value);
            copied = m.end();
        }
        return out.append(text, copied, text.length()).toString();
    }

    /** A name or personal message to put in a sentence: one line, and without codes even if removing some has joined others. */
    public static String plain(String withCodes) { return PlusText.literal(PlusText.plainName(withCodes).replaceAll("\\s+", " ").trim()); }

    public static String noIcons(String text) {
        StringBuilder out = new StringBuilder();
        Matcher link = LINK.matcher(text);
        int copied = 0;
        while (link.find()) {
            out.append(broken(ICON, text.substring(copied, link.start()))).append(link.group());
            copied = link.end();
        }
        return out.append(broken(ICON, text.substring(copied))).toString();
    }

    /** Puts a mark after the first character of every code. */
    static String broken(Pattern codes, String text) {
        StringBuilder s = new StringBuilder(text);
        for (int from = 0; ; ) {
            Matcher m = codes.matcher(s);
            if (from > s.length() || !m.find(from)) return s.toString();
            from = m.start() + 2;
            s.insert(m.start() + 1, MARK);
        }
    }

    /** Only marks that break a code count: some scripts use the same character between words. */
    public static boolean isMark(CharSequence s, int i) { return i > 0 && s.charAt(i) == MARK && STARTS.indexOf(s.charAt(i - 1)) >= 0; }

    public static String withoutMarks(String text) {
        if (text.indexOf(MARK) < 0) return text;
        StringBuilder s = new StringBuilder(text);
        for (int i = s.length() - 1; i > 0; i--) if (isMark(s, i)) s.deleteCharAt(i);
        return s.toString();
    }
}
