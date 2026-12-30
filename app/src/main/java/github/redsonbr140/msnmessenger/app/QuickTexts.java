package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

import github.redsonbr140.msnmessenger.core.ChatCommand;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Outgoing;
import github.redsonbr140.msnmessenger.core.QuickText;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The saved messages, the same for every account on this phone, and the values of the tags in a message. */
public final class QuickTexts {
    private static final String LIST = "list";

    private QuickTexts() { }

    /** A new list each time. */
    public static List<QuickText> all() { return QuickText.read(file().getString(LIST, null)); }

    public static void set(List<QuickText> all) { file().edit().putString(LIST, QuickText.write(all)).commit(); }

    /** The text a message has for this contact, with its tags replaced. May be empty, if it was only a tag without a value. */
    public static String compose(ChatCommand message, String peer) {
        App app = App.get();
        Contact contact = app.msn.contact(peer), self = app.msn.self();
        Date now = new Date();
        Map<String, String> values = new HashMap<String, String>();
        values.put(Outgoing.TIME, DateFormat.getTimeFormat(app).format(now));
        values.put(Outgoing.DATE, DateFormat.getMediumDateFormat(app).format(now));
        values.put(Outgoing.NAME, name(contact, peer));
        values.put(Outgoing.MAIL, peer);
        values.put(Outgoing.MESSAGE, contact == null ? "" : Outgoing.plain(ContactNames.message(contact)));
        values.put(Outgoing.MY_NAME, name(self, app.account()));
        values.put(Outgoing.MY_MESSAGE, self == null ? "" : Outgoing.plain(ContactNames.message(self)));
        return Outgoing.text(message, values);
    }

    /** The name the person chose, never the user's private nickname for a contact: this goes out. */
    private static String name(Contact c, String address) {
        String name = c == null ? "" : Outgoing.plain(ContactNames.own(c));
        return name.length() == 0 ? address : name;
    }

    private static SharedPreferences file() { return App.get().getSharedPreferences("quicktexts", Context.MODE_PRIVATE); }
}
