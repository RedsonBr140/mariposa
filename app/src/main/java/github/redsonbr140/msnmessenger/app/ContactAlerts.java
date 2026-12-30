package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Notifications;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.ContactWatch.Change;
import github.redsonbr140.msnmessenger.core.ContactWatch.Kind;
import github.redsonbr140.msnmessenger.ui.ConversationActivity;
import github.redsonbr140.msnmessenger.ui.EventText;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Which contacts the user wants to hear about, per account, and telling the user. Main thread only. */
public final class ContactAlerts {
    /** Beside one bit for each Kind. */
    public static final int NOTIFY = 1 << 8, SOUND = 1 << 9;

    private static final Set<String> shown = new HashSet<String>();

    private ContactAlerts() { }

    public static int bit(Kind kind) { return 1 << kind.ordinal(); }

    /** 0 when there are none. */
    public static int get(Contact c) { return file().getInt(key(c), 0); }

    public static void set(Contact c, int alerts) {
        SharedPreferences.Editor edit = file().edit();
        if (alerts == 0) edit.remove(key(c)); else edit.putInt(key(c), alerts);
        edit.commit();
    }

    /** Changes of one contact, made at the same time. */
    static void announce(App app, Contact contact, List<Change> changes) {
        int alerts = get(contact);
        if (alerts == 0) return;
        StringBuilder text = new StringBuilder();
        boolean sound = false;
        for (Change c : changes) {
            if (!c.live || (alerts & bit(c.kind)) == 0) continue;
            text.append(text.length() == 0 ? "" : ", ").append(EventText.plain(app, c));
            // MessengerService has already played it for everyone who comes online.
            if (c.kind != Kind.SIGNED_IN || !app.prefs.is(Prefs.RING_ONLINE, true)) sound = true;
        }
        if (text.length() == 0) return;
        if (sound && (alerts & SOUND) != 0 && !app.session.silent()) Sounds.play(app, R.raw.upline);
        if ((alerts & NOTIFY) == 0) return;
        shown.add(contact.email);
        if (AppLock.concealing()) {
            String title = app.getString(R.string.app_name), news = app.getString(R.string.alerts_concealed);
            Notifications.showAlert(app, app.getString(R.string.alerts_channel), contact.email, R.drawable.msn, news, title, news,
                    ConversationActivity.intent(app, contact.email));
            return;
        }
        String name = ContactNames.plain(contact);
        Notifications.showAlert(app, app.getString(R.string.alerts_channel), contact.email, R.drawable.msn, name + " " + text, name, text.toString(),
                ConversationActivity.intent(app, contact.email));
    }

    static void cancelAll(Context c) {
        for (String email : shown) Notifications.cancelAlert(c, email);
        shown.clear();
    }

    private static String key(Contact c) { return App.get().account().toLowerCase(Locale.US) + " " + c.email; }

    private static SharedPreferences file() { return App.get().getSharedPreferences("alerts", Context.MODE_PRIVATE); }
}
