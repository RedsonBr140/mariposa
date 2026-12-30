package github.redsonbr140.msnmessenger.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The personalized status of one account: what is shown because of it, and what comes back afterwards. It only decides; the
 * caller sends name() and message() to the server and stores write() before doing so.
 *
 * It is kept after the status has ended, until a sign-in shows that the server has the user's own name and message again: the
 * connection may drop, or the process end, before they arrive there.
 */
public final class ActiveStatus {
    /** Limits of the server for a display name: characters, and characters once percent-encoded. */
    static final int MAX_NAME = 129, MAX_ENCODED = 387;
    private static final int MAX_SENT = 8;

    /** The display name or the personal message. */
    private static final class Value {
        /** What the user has without a personalized status, what should be there now, and what the server gave at the last sign-in. */
        String own, shown, given;
        /** What personalized statuses have put there; finding one of these again does not make it the user's own. */
        List<String> sent = new ArrayList<String>();

        void show(String text) {
            shown = text;
            if (text.equals(own)) return;
            sent.remove(text);
            sent.add(text);
            if (sent.size() > MAX_SENT) sent.remove(0);
        }

        boolean knows(String text) { return text.equals(shown) || text.equals(own) || text.equals(given) || sent.contains(text); }
    }

    private StatusPreset preset;
    private Presence before;
    private long until;
    private Value name = new Value(), message = new Value();

    private ActiveStatus() { }

    /**
     * Turns a personalized status on. previous: the state of this account, or null. presence, name and message are the current
     * ones; givenName and givenMessage are those the server gave at sign-in.
     */
    public static ActiveStatus start(ActiveStatus previous, StatusPreset preset, Presence presence, String name, String message,
                                     String givenName, String givenMessage, long now) {
        ActiveStatus s = previous == null ? new ActiveStatus() : previous;
        if (s.preset == null) {
            s.before = presence;
            s.name.own = name;
            s.message.own = message;
        } else s.noticed(name, message);
        s.name.given = givenName;
        s.message.given = givenMessage;
        s.preset = preset;
        s.until = preset.minutes == 0 ? 0 : now + preset.minutes * 60000L;
        s.show();
        return s;
    }

    public void end() { preset = null; until = 0; show(); }

    private void show() {
        name.show(preset == null ? name.own : tagged(name.own, preset.tag));
        message.show(preset == null || preset.message.length() == 0 ? message.own : preset.message);
    }

    /** Null once it has ended. */
    public StatusPreset preset() { return preset; }
    /** The status to return to. */
    public Presence before() { return before; }
    public String name() { return name.shown; }
    public String message() { return message.shown; }
    /** The user's name without the tag. */
    public String ownName() { return name.own; }

    /** Milliseconds until it ends by itself: 0 if that is due, -1 for never. Setting the clock back never makes it longer. */
    public long left(long now) {
        return preset == null || until == 0 ? -1 : Math.max(0, Math.min(until - now, preset.minutes * 60000L));
    }

    /** The user typed another name. The tag stays at its end while the status is on. */
    public void editName(String text) {
        name.own = preset == null ? text : untagged(text, preset.tag);
        name.show(preset == null ? name.own : tagged(name.own, preset.tag));
    }

    /** The user typed another personal message, which replaces the one of the status. */
    public void editMessage(String text) { message.own = text; message.show(text); }

    /** Current values while signed in. True if the user has changed one of them some other way. */
    public boolean noticed(String currentName, String currentMessage) {
        boolean newName = !name.knows(currentName), newMessage = !message.knows(currentMessage);
        if (newName) editName(currentName);
        if (newMessage) editMessage(currentMessage);
        return newName || newMessage;
    }

    /** Values from the server after signing in. True if everything is back to normal and this state can be forgotten. */
    public boolean signedIn(String currentName, String currentMessage) {
        if (preset == null) {   // what the server gives counts, unless it is left over from a personalized status
            if (!name.sent.contains(currentName)) name.own = name.shown = currentName;
            if (!message.sent.contains(currentMessage)) message.own = message.shown = currentMessage;
        } else noticed(currentName, currentMessage);
        name.given = currentName;
        message.given = currentMessage;
        return preset == null && name.shown.equals(currentName) && message.shown.equals(currentMessage);
    }

    /** The name with the tag after it. A name that is too long for that is shortened, between its formatting codes. */
    static String tagged(String name, String tag) {
        if (tag.length() == 0 || !untagged(name, tag).equals(name)) return name;
        String plain = PlusText.plainName(name);
        for (int end = name.length(); end > 0; end--) {
            if (end < name.length() && Character.isLowSurrogate(name.charAt(end))) continue;
            String start = name.substring(0, end);
            // Half a code would show up as text.
            if (end < name.length() && !plain.startsWith(PlusText.plainName(start))) continue;
            if (PlusText.plainName(start).trim().length() == 0) break;
            if (end < name.length()) start = start.trim();
            String result = start + (formatted(start) ? "\u00b70" : "") + " " + tag;
            if (fits(result)) return result;
        }
        return name;
    }

    /** Whether a formatting code is still open at the end, so that it would go on in the tag. */
    private static boolean formatted(String name) {
        PlusText p = PlusText.name(name + " x");
        int last = p.text.length() - 1;
        return p.style[last] != 0 || p.colour[last] != 0 || p.background[last] != 0;
    }

    static boolean fits(String name) {
        int encoded = 0;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 128) encoded += c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-_.~".indexOf(c) >= 0 ? 1 : 3;
            else encoded += c < 0x800 || Character.isHighSurrogate(c) || Character.isLowSurrogate(c) ? 6 : 9;
        }
        return name.length() <= MAX_NAME && encoded <= MAX_ENCODED;
    }

    /** Takes the tag off again, also when formatting codes have been put around the whole name. */
    static String untagged(String name, String tag) {
        for (String text = name; tag.length() > 0; name = text) {
            int at = text.lastIndexOf(" " + tag);
            if (at <= 0) break;
            String after = text.substring(at + 1 + tag.length());
            if (PlusText.plainName(after).trim().length() > 0) break;
            text = (text.substring(0, at) + after).trim();
            if (PlusText.plainName(text).trim().length() == 0) break;
        }
        return name;
    }

    public String write() {
        return StatusPreset.join(preset == null ? "" : preset.write(), before.name(), String.valueOf(until), write(name), write(message));
    }

    private static String write(Value v) {
        List<String> f = new ArrayList<String>();
        f.add(v.own); f.add(v.shown); f.add(v.given);
        f.addAll(v.sent);
        return StatusPreset.join(f.toArray(new String[f.size()]));
    }

    /** Null if there is none, or it is damaged. */
    public static ActiveStatus read(String line) {
        List<String> f = StatusPreset.split(line);
        if (f.size() < 5) return null;
        ActiveStatus s = new ActiveStatus();
        try {
            s.preset = f.get(0).length() == 0 ? null : StatusPreset.read(f.get(0));
            s.before = Presence.valueOf(f.get(1));
            s.until = Long.parseLong(f.get(2));
        } catch (IllegalArgumentException e) { return null; }
        s.name = readValue(f.get(3));
        s.message = readValue(f.get(4));
        return s.name == null || s.message == null ? null : s;
    }

    private static Value readValue(String line) {
        List<String> f = StatusPreset.split(line);
        if (f.size() < 3) return null;
        Value v = new Value();
        v.own = f.get(0); v.shown = f.get(1); v.given = f.get(2);
        v.sent = new ArrayList<String>(f.subList(3, f.size()));
        return v;
    }
}
