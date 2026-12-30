package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;

import github.redsonbr140.msnmessenger.compat.Secrets;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Accounts that have signed in on this phone, with their sign-in options.
 * A password is stored only if the user asked for it, encrypted from Android 4.3 on (see Secrets). Older versions have no key
 * store: there only the app's private storage protects it.
 */
public final class Accounts {
    public static final class Account {
        public final String email;
        /** Null when it is not remembered. */
        public String password;
        public boolean remember, autoLogin, hidden, silent;
        long lastUsed;

        public Account(String email) { this.email = email.trim().toLowerCase(Locale.US); }
    }

    private final Context context;
    private final SharedPreferences file;
    /** Decrypted passwords by their encrypted form: decrypting is slow. */
    private final Map<String, String> opened = new HashMap<String, String>();

    Accounts(Context c) {
        context = c;
        file = c.getSharedPreferences("accounts", Context.MODE_PRIVATE);
        if (Secrets.available()) new Thread(this::encryptOld, "accounts").start();
    }

    /** Passwords stored by a version that did not encrypt them. */
    private void encryptOld() {
        for (String email : file.getAll().keySet()) {
            synchronized (this) {
                String stored = file.getString(email, null);
                try { if (stored != null && new JSONObject(stored).has("password")) write(find(email)); }
                catch (JSONException e) { /* damaged entry */ }
            }
        }
    }

    /** Most recently used first. */
    public List<Account> all() {
        List<Account> out = new ArrayList<Account>();
        for (String email : file.getAll().keySet()) out.add(find(email));
        Collections.sort(out, (a, b) -> a.lastUsed < b.lastUsed ? 1 : a.lastUsed > b.lastUsed ? -1 : 0);
        return out;
    }

    public Account last() {
        List<Account> all = all();
        return all.isEmpty() ? null : all.get(0);
    }

    /** Null when unknown. */
    public synchronized Account find(String email) {
        String stored = file.getString(email.trim().toLowerCase(Locale.US), null);
        if (stored == null) return null;
        Account account = new Account(email);
        try {
            JSONObject json = new JSONObject(stored);
            account.password = json.has("sealed") ? open(json.getString("sealed")) : json.has("password") ? json.getString("password") : null;
            account.remember = json.optBoolean("remember");
            account.autoLogin = json.optBoolean("autoLogin");
            account.hidden = json.optBoolean("hidden");
            account.silent = json.optBoolean("silent");
            account.lastUsed = json.optLong("lastUsed");
        } catch (JSONException e) { /* damaged entry: the user types the options again */ }
        return account;
    }

    /** Null when it cannot be decrypted any more: the user types it again. */
    private String open(String sealed) {
        if (!opened.containsKey(sealed)) opened.put(sealed, Secrets.open(context, sealed));
        return opened.get(sealed);
    }

    /** Saves the options and makes this the last used account. */
    void save(Account account) {
        account.lastUsed = System.currentTimeMillis();
        write(account);
    }

    private synchronized void write(Account account) {
        try {
            JSONObject json = new JSONObject().put("remember", account.remember).put("autoLogin", account.autoLogin)
                    .put("hidden", account.hidden).put("silent", account.silent).put("lastUsed", account.lastUsed);
            if (account.remember && account.password != null) {
                String sealed = sealed(account);
                json.put(sealed != null ? "sealed" : "password", sealed != null ? sealed : account.password);
            }
            file.edit().putString(account.email, json.toString()).commit();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** The stored form again if the password is still the same. */
    private String sealed(Account account) throws JSONException {
        String stored = file.getString(account.email, null);
        String old = stored == null ? "" : new JSONObject(stored).optString("sealed");
        if (old.length() > 0 && account.password.equals(open(old))) return old;
        String sealed = Secrets.seal(context, account.password);
        if (sealed != null) opened.put(sealed, account.password);
        return sealed;
    }

    public void forgetPassword(String email) {
        Account account = find(email);
        if (account == null) return;
        account.password = null;
        account.remember = account.autoLogin = false;
        write(account);
    }

    public void remove(String email) { file.edit().remove(email.trim().toLowerCase(Locale.US)).commit(); }

    /** For an account whose password was refused: trying again at every start would only repeat the failure. */
    void stopAutoLogin(String email) {
        Account account = find(email);
        if (account == null || !account.autoLogin) return;
        account.autoLogin = false;
        write(account);
    }
}
