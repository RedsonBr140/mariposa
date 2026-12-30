package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;

import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.PlusText;

/**
 * Names and personal messages as the interface shows them. With the setting "do not update contact nicknames and
 * signatures" on, a contact keeps the ones first seen after it was turned on. A nickname from Nicknames goes before both.
 */
public final class ContactNames {
    private ContactNames() { }

    /** The nickname the user gave, or else the contact's own name; with its Messenger Plus! codes, for Emoticons.formatSmall. Never empty. */
    public static String name(Contact c) {
        String nickname = Nicknames.get(c);
        return nickname != null ? nickname : own(c);
    }

    /** The name the contact chose, with its codes. Never empty: falls back to the address. */
    public static String own(Contact c) {
        String name = kept("name:", c, c.displayName);
        return name == null || name.trim().length() == 0 ? c.email : name;
    }

    /** The name without formatting codes, for sentences, notifications, sorting and searching. Never empty. */
    public static String plain(Contact c) {
        String name = PlusText.plainName(name(c));
        return name.trim().length() == 0 ? c.email : name;
    }

    public static String message(Contact c) {
        String message = kept("message:", c, c.personalMessage);
        return message == null ? "" : message;
    }

    /** Applies the setting. Turning it on remembers the current values, turning it off forgets them. */
    public static void setKept(boolean keep) {
        App.get().prefs.set(Prefs.KEEP_NAMES, keep);
        file().edit().clear().commit();
        if (keep) for (Contact c : App.get().msn.contacts()) { own(c); message(c); }
    }

    private static String kept(String kind, Contact c, String current) {
        App app = App.get();
        if (!app.prefs.is(Prefs.KEEP_NAMES, false) || c.email.equals(app.account())) return current;
        String key = kind + c.email, stored = file().getString(key, null);
        if (stored != null) return stored;
        // Before the first status update there is nothing to keep yet.
        if (current != null && current.length() > 0 && !current.equals(c.email)) file().edit().putString(key, current).commit();
        return current;
    }

    private static SharedPreferences file() { return App.get().getSharedPreferences("names", Context.MODE_PRIVATE); }
}
