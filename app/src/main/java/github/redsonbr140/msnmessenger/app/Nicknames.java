package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;

import github.redsonbr140.msnmessenger.core.Contact;

import java.util.Locale;

/** Names the user gives to contacts. They stay on this phone, separately for each account that signs in here. */
public final class Nicknames {
    private Nicknames() { }

    /** With its Messenger Plus! codes, or null if the contact has none. */
    public static String get(Contact c) { return isSelf(c) ? null : file().getString(key(c), null); }

    /** Tells the open screens too. An empty nickname brings the contact's own name back. */
    public static void set(Contact c, String nickname) {
        SharedPreferences.Editor edit = file().edit();
        if (nickname.trim().length() == 0) edit.remove(key(c)); else edit.putString(key(c), nickname.trim());
        edit.commit();
        App.get().events.onContactChanged(c);
    }

    private static boolean isSelf(Contact c) { return c.email.equalsIgnoreCase(App.get().account()); }

    private static String key(Contact c) { return String.valueOf(App.get().account()).toLowerCase(Locale.US) + " " + c.email; }

    private static SharedPreferences file() { return App.get().getSharedPreferences("nicknames", Context.MODE_PRIVATE); }
}
