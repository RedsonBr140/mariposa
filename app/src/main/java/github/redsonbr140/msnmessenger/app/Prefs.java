package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;

/** All persistent settings. Use the constants, never literal keys. */
public final class Prefs {
    public static final String
            /** Last account that signed in; its options are in Accounts. */
            EMAIL = "email",
            /** A session is open, so it is restored after Android ends the process. */
            ACTIVE = "active",
            ONLY_ONLINE = "onlyOnline", SORT_BY_STATE = "sortByState", NIGHT = "night",
            RING_ONLINE = "ringOnline", RING_MESSAGE = "ringMessage", SYSTEM_MESSAGES = "systemMessages",
            KEEP_AVATARS = "keepAvatars", KEEP_NAMES = "keepNames", SHORTCUT = "shortcut",
            AUTO_REPLY = "autoReply", AUTO_REPLY_TEXT = "autoReplyText",
            /** Followed by ":" and the account: addresses of its open chats, one per line. */
            OPEN_CHATS = "openChats",
            WEIBO_TOKEN = "weiboToken", WEIBO_EXPIRES = "weiboExpires";

    private final SharedPreferences p;

    Prefs(Context c) { p = c.getSharedPreferences("messenger", Context.MODE_PRIVATE); }

    public boolean is(String key, boolean def) { return p.getBoolean(key, def); }
    public void set(String key, boolean v) { p.edit().putBoolean(key, v).commit(); }
    public String get(String key, String def) { return p.getString(key, def); }
    public void set(String key, String v) { p.edit().putString(key, v).commit(); }
    public long getLong(String key) { return p.getLong(key, 0); }
    public void set(String key, long v) { p.edit().putLong(key, v).commit(); }
    public void remove(String key) { p.edit().remove(key).commit(); }
    public boolean night() { return is(NIGHT, false); }
}
