package github.redsonbr140.msnmessenger.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;

/**
 * Tells what contacts did from what merely arrived. Right after signing in the server reports everybody at once, and when the
 * connection drops everybody turns offline; neither is news. So nothing is compared until that flood has settled, and then
 * everything is compared at once with what was known before: differences are recorded, but not announced.
 * It keeps its own copies, because contacts are changed in place. Times are in milliseconds on a clock that never jumps.
 */
public final class ContactWatch {
    /** The flood is over when this long has passed since signing in, and BURST since the last report; or LATEST at most. */
    static final long QUIET = 10 * 1000, BURST = 3 * 1000, LATEST = 60 * 1000;
    /** The name and personal message of a contact who signs in may follow a moment later. */
    static final long ARRIVAL = 10 * 1000;

    public enum Kind { SIGNED_IN, SIGNED_OUT, STATUS, NAME, MESSAGE }

    public static final class Change {
        public String email;
        /** The contact's own name, with its codes. */
        public String name;
        public Kind kind;
        /** The new Presence constant, name or personal message. */
        public String value;
        /** False when it happened out of our sight and was only noticed now: not to be announced. */
        public boolean live;
        /** Wall clock; set by whoever records it. */
        public long time;
    }

    /** A contact at one moment. */
    public static final class Seen {
        public final String email, name, message;
        public final Presence presence;

        public Seen(Contact c) { this(c.email, c.presence, c.displayName, c.personalMessage); }

        public Seen(String email, Presence presence, String name, String message) {
            this.email = email;
            this.presence = shown(presence);
            this.name = name;
            this.message = message;
        }

        public boolean online() { return presence != Presence.OFFLINE; }
    }

    private static final class State {
        /** Null before the first look. */
        Presence presence;
        /** As last seen. */
        String name, message;
        /** The last ones certain to be the contact's own, also from earlier sessions; null when there are none. */
        String knownName, knownMessage;
        /** A contact who is new here has no past to compare with. */
        boolean fresh;
        long quietUntil;
    }

    private final Map<String, State> states = new HashMap<String, State>();
    private boolean connected, settled;
    private long quietUntil, latest;

    /** Differences between these are not visible in the interface. */
    private static Presence shown(Presence p) {
        return p == Presence.HIDDEN ? Presence.OFFLINE : p == Presence.IDLE || p == Presence.LUNCH ? Presence.AWAY : p;
    }

    /** What an earlier session knew; either may be null. */
    public void remember(String email, String name, String message) {
        State t = state(email);
        if (t.knownName == null) t.knownName = name;
        if (t.knownMessage == null) t.knownMessage = message;
    }

    public void connected(long now) {
        connected = true;
        settled = false;
        quietUntil = now + QUIET;
        latest = now + LATEST;
    }

    public void disconnected() { connected = settled = false; }

    public boolean settled() { return settled; }

    /** Something arrived before the flood had settled. */
    public void flood(long now) { if (connected && !settled) quietUntil = Math.min(latest, Math.max(quietUntil, now + BURST)); }

    /** How long until settle may be called; 0 if it is due. */
    public long settlesIn(long now) { return Math.max(0, quietUntil - now); }

    /** The first look at the whole contact list after signing in. */
    public List<Change> settle(List<Seen> contacts, long now) {
        List<Change> out = new ArrayList<Change>();
        if (!connected || settled) return out;
        keep(contacts);
        for (Seen s : contacts) compare(s, now, false, out);
        settled = true;
        return out;
    }

    /** A contact reported a change, or nothing new. */
    public List<Change> changed(Seen s, long now) {
        List<Change> out = new ArrayList<Change>();
        if (settled) compare(s, now, true, out);
        return out;
    }

    /** Contacts were added or removed. */
    public void listed(List<Seen> contacts, long now) {
        if (!settled) return;
        keep(contacts);
        for (Seen s : contacts) if (!states.containsKey(s.email)) compare(s, now, true, new ArrayList<Change>());
    }

    /** The contacts online when last seen, with the name and message to remember, null where not known. */
    public List<Seen> online() {
        List<Seen> out = new ArrayList<Seen>();
        for (String email : states.keySet()) {
            Seen s = known(email);
            if (s.online()) out.add(s);
        }
        return out;
    }

    public Seen known(String email) {
        State t = state(email);
        return new Seen(email, t.presence == null ? Presence.OFFLINE : t.presence, t.knownName, t.knownMessage);
    }

    private State state(String email) {
        State t = states.get(email);
        if (t == null) states.put(email, t = new State());
        return t;
    }

    private void keep(List<Seen> contacts) {
        Set<String> emails = new HashSet<String>();
        for (Seen s : contacts) emails.add(s.email);
        states.keySet().retainAll(emails);
    }

    private static void compare(State t, Seen s, long now, boolean live, List<Change> out) {
        boolean quiet = !live || now < t.quietUntil;
        if (t.presence == null) {
            t.fresh = live;
            t.presence = s.presence;
            t.quietUntil = now + ARRIVAL;
            quiet = true;
        } else if (t.presence != s.presence) {
            boolean was = t.presence != Presence.OFFLINE;
            if (!t.fresh || !quiet) add(out, s, !was ? Kind.SIGNED_IN : s.online() ? Kind.STATUS : Kind.SIGNED_OUT, s.presence.name(), live);
            t.presence = s.presence;
            if (!was) { t.quietUntil = now + ARRIVAL; quiet = true; }
        }
        if (!quiet) t.fresh = false;
        // Offline people have the name of the address book and no message: not what they last chose.
        if (!s.online()) return;
        if (!blank(s.name) && !s.name.equals(s.email)) {
            if (quiet ? t.knownName != null && !s.name.equals(t.knownName) : !s.name.equals(t.name)) add(out, s, Kind.NAME, s.name, !quiet);
            t.knownName = s.name;
        }
        t.name = s.name;
        // Empty may still mean "not received yet" for someone who has just arrived.
        String message = s.message == null ? "" : s.message;
        if (!quiet || !blank(message)) {
            if (quiet ? t.knownMessage != null && !message.equals(t.knownMessage) : !message.equals(t.message)) add(out, s, Kind.MESSAGE, message, !quiet);
            t.knownMessage = message;
        }
        t.message = message;
    }

    private void compare(Seen s, long now, boolean live, List<Change> out) { compare(state(s.email), s, now, live, out); }

    private static boolean blank(String s) { return s == null || s.trim().length() == 0; }

    private static void add(List<Change> out, Seen s, Kind kind, String value, boolean live) {
        Change c = new Change();
        c.email = s.email; c.name = s.name; c.kind = kind; c.value = value; c.live = live;
        out.add(c);
    }
}
