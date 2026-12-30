package github.redsonbr140.msnmessenger.core;

import java.util.Locale;

/**
 * What the text typed in a chat asks for.
 *
 * It is a command if it starts with "/" and one word of only the letters a to z, such as "/nudge" or "/me waves". So "/home/user",
 * "/ hello" and "/2" are ordinary text. A command that does not exist, or that is used wrongly, is never sent.
 * "//text" sends "/text".
 */
public final class ChatCommand {
    public enum Kind {
        /** Not a command: argument is what to send. */
        TEXT,
        /** argument is the word that is not a command. */
        UNKNOWN,
        /** The command in argument lacks its text, or has one it does not take. */
        MISUSED,
        /** inner is what to send to every open chat. */
        ALL,
        /** "/text": argument is a message in which formatting codes are only text. */
        PLAIN,
        NOICON, BRB, LUNCH, CALL, CLOSE, SIGNOUT,
        /** argument is what to look for in this chat, or empty to be asked. */
        FIND,
        /** Brings up the app lock. */
        LOCK,
        NUDGE, ME, ONLINE, BUSY, AWAY, INVISIBLE, NAME, PSM, CLEAR, BLOCK, UNBLOCK, HELP
    }

    public final Kind kind;
    public final String argument;

    /** Only for ALL: its text, which may itself be a command. */
    public final ChatCommand inner;

    private ChatCommand(Kind kind, String argument) { this(kind, argument, null); }
    ChatCommand(Kind kind, String argument, ChatCommand inner) { this.kind = kind; this.argument = argument; this.inner = inner; }

    /** Whether this only sends a message, whose text Outgoing makes. */
    public boolean isMessage() { return kind == Kind.TEXT || kind == Kind.ME || kind == Kind.NOICON || kind == Kind.PLAIN; }

    /** A message as it could be typed. */
    public String typed() { return kind == Kind.TEXT ? argument : (kind == Kind.PLAIN ? "/text " : "/" + kind.name().toLowerCase(Locale.US) + " ") + argument; }

    /** Whether the command with this name goes with a text. */
    public static boolean needsText(String word) {
        Kind k = kind(word);
        return k == Kind.ME || k == Kind.NAME || k == Kind.ALL || k == Kind.NOICON || k == Kind.PLAIN;
    }

    public static ChatCommand parse(String text) {
        if (text.startsWith("//")) return new ChatCommand(Kind.TEXT, text.substring(1));
        int end = 1;
        while (end < text.length() && isLetter(text.charAt(end))) end++;
        if (!text.startsWith("/") || end == 1 || end < text.length() && !Character.isWhitespace(text.charAt(end))) return new ChatCommand(Kind.TEXT, text);
        String word = text.substring(1, end).toLowerCase(Locale.US), rest = text.substring(end).trim();
        Kind kind = kind(word);
        if (kind == Kind.UNKNOWN) return new ChatCommand(kind, word);
        if (kind == Kind.FIND) return new ChatCommand(kind, rest);
        // "/psm" on its own removes the personal message.
        if (kind != Kind.PSM && needsText(word) == (rest.length() == 0)) return new ChatCommand(Kind.MISUSED, word);
        return new ChatCommand(kind, rest, kind == Kind.ALL ? parse(rest) : null);
    }

    private static boolean isLetter(char c) { return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z'; }

    private static Kind kind(String word) {
        if (word.equals("text")) return Kind.PLAIN;
        if (word.equals("plain")) return Kind.UNKNOWN;
        if (word.equals("msgall")) return Kind.ALL;
        if (word.equals("onphone")) return Kind.CALL;
        for (Kind k : Kind.values()) if (k.compareTo(Kind.MISUSED) > 0 && k.name().toLowerCase(Locale.US).equals(word)) return k;
        return Kind.UNKNOWN;
    }
}
