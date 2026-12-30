package github.redsonbr140.msnmessenger.app;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.core.Presence;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Answers for the user while the status is away or busy: once per contact, until the user is back or writes to that contact.
 * Main thread only.
 */
public final class AutoReply extends Events.Adapter {
    /** How automatic replies start, ours in every language and those of other programs. They are never answered. */
    private static final String[] MARKS = { "automatic reply", "automatic message", "auto-reply", "auto reply", "autoreply",
            "auto-message", "auto message", "automessage", "\u81ea\u52a8\u56de\u590d", "\u81ea\u52d5\u56de\u8986", "\u81ea\u52d5\u56de\u5fa9" };

    private final App app;
    private final Set<String> answered = new HashSet<String>();

    AutoReply(App app) { this.app = app; }

    /** The user's text, or the standard one. */
    public String text() {
        String text = app.prefs.get(Prefs.AUTO_REPLY_TEXT, "").trim();
        return text.length() == 0 ? app.getString(R.string.auto_reply_default) : text;
    }

    /** The user wrote to this contact. */
    public void forget(String peer) { answered.remove(peer); }

    public void reset() { answered.clear(); }

    /** Between away and busy the contacts already answered stay so. */
    void presenceChosen(Presence presence) { if (!away(presence)) reset(); }

    private static boolean away(Presence p) { return p != Presence.ONLINE && p != Presence.HIDDEN && p != Presence.OFFLINE; }

    @Override public void onMessage(Message m) {
        if (!m.incoming || m.offline || m.type != Message.Type.TEXT && m.type != Message.Type.NUDGE) return;
        String special = app.statuses.reply();   // of a personalized status: replaces the usual text and conditions
        if (special == null && (!app.prefs.is(Prefs.AUTO_REPLY, false) || !away(app.session.presence())) || !app.msn.isSignedIn()) return;
        if (m.peer.equals(app.visiblePeer) || m.type == Message.Type.TEXT && isAutomatic(m.text)) return;
        Contact contact = app.msn.contact(m.peer);
        if (contact != null && contact.blocked || !answered.add(m.peer)) return;
        app.deliver(m.peer, app.getString(R.string.auto_reply_sent, special != null ? special : text()));
    }

    private static boolean isAutomatic(String text) {
        if (text == null) return false;
        String start = PlusText.plainMessage(text).toLowerCase(Locale.US).replaceFirst("^[\\s\\p{Punct}]+", "");
        for (String mark : MARKS) if (start.startsWith(mark)) return true;
        return false;
    }
}
