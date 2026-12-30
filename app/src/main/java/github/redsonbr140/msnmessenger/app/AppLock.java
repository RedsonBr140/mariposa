package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Notifications;
import github.redsonbr140.msnmessenger.core.LockCode;
import github.redsonbr140.msnmessenger.core.MsnClient;
import github.redsonbr140.msnmessenger.ui.ConversationActivity;

/**
 * The optional password in front of every screen. BaseActivity asks here on each resume and brings up LockActivity. Only
 * the screens are locked: the service, the history and incoming messages go on, and nothing is encrypted. Main thread only.
 */
public final class AppLock {
    private static final String CODE = "code", FAILURES = "failures", FAILED_AT = "failedAt";
    /** Going from one screen to the next takes less than this. */
    private static final long LEAVING = 1000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** A new process starts locked. Means nothing while no password is set. */
    private static boolean locked = true;
    private static long leftAt;
    /** The message notification that was shown last tells who wrote what. */
    private static boolean revealing;
    private static boolean erased;

    private AppLock() { }

    private static SharedPreferences file() { return App.get().getSharedPreferences("lock", Context.MODE_PRIVATE); }

    public static boolean enabled() { return file().contains(CODE); }

    public static boolean isLocked() {
        if (!enabled()) return false;
        if (LockCode.expired(leftAt, SystemClock.elapsedRealtime())) locked = true;
        return locked;
    }

    public static void lock() {
        locked = true;
        MAIN.post(CONCEAL);
    }

    /** A screen comes to the front. Tells whether the app is locked. */
    public static boolean returned() {
        boolean now = isLocked();
        leftAt = 0;
        return now;
    }

    /** No screen is in front any more. */
    public static void left() {
        leftAt = SystemClock.elapsedRealtime();
        MAIN.removeCallbacks(CONCEAL);
        if (enabled()) MAIN.postDelayed(CONCEAL, LEAVING);
    }

    // The password

    /** Sets or replaces the password. done runs on the main thread. */
    public static void set(String password, MsnClient.Callback done) {
        new Thread(() -> {
            String code = LockCode.create(password);
            MAIN.post(() -> {
                locked = false;
                file().edit().clear().putString(CODE, code).commit();
                done.onResult(true, null);
            });
        }, "lock").start();
    }

    public static void turnOff() { file().edit().clear().commit(); }

    /** Unlocks if the password is right. Refuses at once while waitSeconds() is above 0. done runs on the main thread. */
    public static void tryPassword(String password, MsnClient.Callback done) {
        if (waitSeconds() > 0) { done.onResult(false, null); return; }
        // Counted before the check, so that ending the app in the middle of it gains nothing.
        file().edit().putInt(FAILURES, file().getInt(FAILURES, 0) + 1).putLong(FAILED_AT, SystemClock.elapsedRealtime()).commit();
        String code = file().getString(CODE, null);
        new Thread(() -> {
            boolean right = LockCode.matches(password, code);
            MAIN.post(() -> {
                if (right) {
                    locked = false;
                    file().edit().remove(FAILURES).remove(FAILED_AT).commit();
                }
                done.onResult(right, null);
            });
        }, "lock").start();
    }

    /** How long wrong attempts still hold up the next one. */
    public static int waitSeconds() {
        long now = SystemClock.elapsedRealtime(), failedAt = file().getLong(FAILED_AT, 0);
        if (now < failedAt) file().edit().putLong(FAILED_AT, failedAt = now).commit();   // the phone was restarted
        return (int) ((LockCode.waitAfter(file().getInt(FAILURES, 0), failedAt, now) + 999) / 1000);
    }

    /** For a forgotten password: removes the lock, but also what it protected most, the way into the account. The history stays. */
    public static void erase() {
        App app = App.get();
        for (Accounts.Account a : app.accounts.all()) app.accounts.forgetPassword(a.email);
        erased = true;
        app.signOut();
        turnOff();
        app.events.onSignedOut(null, "app lock removed");   // the screens behind the lock close or refresh
    }

    /** True once after erase(): the sign-in screen may still hold the password it was filled with. */
    public static boolean takeErased() {
        boolean was = erased;
        erased = false;
        return was;
    }

    // Notifications

    /** Whether a notification must not tell who wrote what: while locked, and as soon as no screen is in front. */
    public static boolean concealing() { return enabled() && (isLocked() || !App.get().inFront()); }

    /** Call before showing a message notification. True if it has been replaced by one that tells nothing. */
    static boolean announce(String peer) {
        revealing = !concealing();
        if (!revealing) showConcealed(peer, false);
        return !revealing;
    }

    private static void showConcealed(String peer, boolean quiet) {
        App app = App.get();
        String title = app.getString(R.string.app_name), text = app.getString(R.string.lock_new_message);
        Notifications.showMessage(app, R.drawable.new_messages, quiet ? null : text, title, text, ConversationActivity.intent(app, peer), quiet);
    }

    /** Replaces the notification that is showing, if it still matters. */
    private static final Runnable CONCEAL = () -> {
        if (concealing()) ContactAlerts.cancelAll(App.get());   // they name people, and the event history has them
        if (!revealing || !concealing()) return;
        revealing = false;
        App app = App.get();
        Conversation c = app.announcedPeer == null ? null : app.conversations.get(app.announcedPeer);
        if (c != null && c.unread > 0) showConcealed(app.announcedPeer, true); else Notifications.cancelMessage(app);
    };
}
