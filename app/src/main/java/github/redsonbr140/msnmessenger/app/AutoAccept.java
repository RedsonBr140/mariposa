package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;

import github.redsonbr140.msnmessenger.core.Contact;

/** The contacts whose files are received without asking, kept for each account that signs in here. See FileRules. */
public final class AutoAccept {
    private AutoAccept() { }

    public static boolean on(Contact c) { return file().getBoolean(key(c), false); }

    public static void set(Contact c, boolean on) {
        SharedPreferences.Editor edit = file().edit();
        if (on) edit.putBoolean(key(c), true); else edit.remove(key(c));
        edit.commit();
    }

    private static String key(Contact c) { return App.get().account() + " " + c.email; }

    private static SharedPreferences file() { return App.get().getSharedPreferences("autoaccept", Context.MODE_PRIVATE); }
}
