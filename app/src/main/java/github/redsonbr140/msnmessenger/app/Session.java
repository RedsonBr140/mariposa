package github.redsonbr140.msnmessenger.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.PowerManager;
import android.util.Log;
import android.os.SystemClock;

import github.redsonbr140.msnmessenger.compat.Alarms;
import github.redsonbr140.msnmessenger.compat.Notifications;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.SignInError;

/** Signing in, staying signed in, and coming back after the connection drops. Main thread only. */
public final class Session extends Events.Adapter {
    public enum State {
        SIGNED_OUT, CONNECTING, SIGNED_IN,
        /** Connection lost; another attempt is scheduled. */
        WAITING
    }

    private static final int[] BACK_OFF_SECONDS = { 5, 15, 30, 60, 120, 300 };
    /** A connection that lasted this long was a good one, so the next drop starts again with the short delays. */
    private static final long STABLE_AFTER = 60 * 1000;

    private final App app;
    private final PowerManager.WakeLock wakeLock;
    private State state = State.SIGNED_OUT;
    private Accounts.Account account;
    private Presence presence = Presence.ONLINE;
    /** Whether a lost connection is restored: true once signed in, and for sign-ins the user did not start by hand. */
    private boolean persistent;
    /** Whether the open chats of this session have been brought back. */
    private boolean restored;
    private int failures;
    private long signedInAt;
    private SignInStep step;

    Session(App app) {
        this.app = app;
        wakeLock = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "msnmessenger:reconnect");
        wakeLock.setReferenceCounted(false);
    }

    public State state() { return state; }
    /** Nobody is signed in or signing in. */
    public boolean idle() { return state == State.SIGNED_OUT; }
    /** The contact list should be on screen, even if the connection is down at the moment. */
    public boolean open() { return state != State.SIGNED_OUT && persistent; }
    /** Progress of the current attempt; null when not connecting. */
    public SignInStep step() { return state == State.CONNECTING ? step : null; }
    /** "Sign in silently": no sounds during this session. */
    public boolean silent() { return account != null && account.silent; }
    public int failures() { return failures; }
    public String email() { return account == null ? null : account.email; }

    /** The status to show: offline while not connected. */
    public Presence presence() { return state == State.SIGNED_IN ? presence : Presence.OFFLINE; }
    /** The status the user chose, also used after reconnecting. */
    public Presence chosenPresence() { return presence; }

    public void setPresence(Presence value) {
        app.statuses.finish();
        applyPresence(value);
    }

    /** Without ending the personalized status. */
    void applyPresence(Presence value) {
        presence = value;
        app.autoReply.presenceChosen(value);
        if (state == State.SIGNED_IN) app.msn.setPresence(value);
    }

    /** The name and message the user typed. Always change them here, so that a personalized status does not undo it later. */
    public void setDisplayName(String name) { app.msn.setDisplayName(app.statuses.nameEdited(name)); }
    public void setPersonalMessage(String text) { app.statuses.messageEdited(text); app.msn.setPersonalMessage(text); }

    /** automatic: not started by the user on the sign-in screen, so keep trying while there is no network. */
    public void signIn(Accounts.Account who, boolean automatic) {
        account = who;
        // ACTIVE is still set when Android ended the process during a session.
        presence = app.statuses.signingIn(who.email, who.hidden, automatic && app.prefs.is(Prefs.ACTIVE, false));
        persistent = automatic;
        restored = false;
        failures = 0;
        app.autoReply.reset();
        app.prefs.set(Prefs.EMAIL, who.email);
        try { app.startService(new Intent(app, MessengerService.class)); }
        catch (IllegalStateException e) { Log.w("Session", "Not in front, so without the service", e); }   // Android 8 and later
        connect();
    }

    /** Signs in again after Android ended the process, if the password is stored. */
    public boolean restore() {
        if (!idle()) return true;
        if (!app.prefs.is(Prefs.ACTIVE, false)) return false;
        Accounts.Account last = app.accounts.find(app.prefs.get(Prefs.EMAIL, ""));
        if (last == null || last.password == null) return false;
        signIn(last, true);
        return true;
    }

    void end() {
        boolean wasIdle = idle();
        state = State.SIGNED_OUT;
        persistent = false;
        account = null;
        app.prefs.set(Prefs.ACTIVE, false);
        Alarms.cancel(app, retryIntent());
        app.statuses.signedOut();
        release();
        app.stopService(new Intent(app, MessengerService.class));
        Notifications.cancelMessage(app);
        if (!wasIdle) app.conversations.clear();
    }

    private void connect() {
        state = State.CONNECTING;
        step = SignInStep.CONNECTING;
        wakeLock.acquire(STABLE_AFTER);
        app.msn.signIn(account.email, account.password, presence);
    }

    @Override public void onSignInProgress(SignInStep s) { step = s; }

    @Override public void onSignedIn() {
        if (idle()) return;
        boolean firstTime = !restored;
        restored = true;
        state = State.SIGNED_IN;
        persistent = true;
        signedInAt = SystemClock.elapsedRealtime();
        app.accounts.save(account);
        app.prefs.set(Prefs.ACTIVE, true);
        release();
        Avatars.publishOwn();
        if (firstTime) app.restoreOpenChats();
    }

    @Override public void onSignedOut(SignInError error, String detail) {
        // Without an error it answers our own signOut(), whose effects are already in place.
        if (error == null || idle()) return;
        if (error == SignInError.NETWORK && persistent) { waitForRetry(); return; }
        if (error == SignInError.BAD_CREDENTIALS) app.accounts.stopAutoLogin(account.email);
        end();
    }

    private void waitForRetry() {
        if (state == State.SIGNED_IN && SystemClock.elapsedRealtime() - signedInAt > STABLE_AFTER) failures = 0;
        int delay = BACK_OFF_SECONDS[Math.min(failures, BACK_OFF_SECONDS.length - 1)];
        failures++;
        state = State.WAITING;
        release();
        Alarms.wake(app, delay * 1000L, retryIntent());
    }

    /** The retry alarm went off, or the network came back. */
    void retry() {
        if (state != State.WAITING) return;
        if (network() == null) waitForRetry(); else connect();
    }

    void networkBack() { if (state == State.WAITING) { Alarms.cancel(app, retryIntent()); connect(); } }

    /** The phone lost its network or moved to another one: the connection is dead even if nobody has told us yet. */
    void networkGone(boolean replaced) {
        if (state != State.SIGNED_IN && !(state == State.CONNECTING && persistent)) return;
        app.msn.signOut();
        if (replaced) connect(); else waitForRetry();
        app.events.onSignedOut(null, "network changed");   // the screens refresh; the session is still open
    }

    /** Type of the connected network, or null. */
    Integer network() {
        NetworkInfo info = ((ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return info != null && info.isConnected() ? info.getType() : null;
    }

    private PendingIntent retryIntent() {
        return PendingIntent.getService(app, 0, new Intent(app, MessengerService.class).setAction(MessengerService.RETRY), Notifications.pendingFlags());
    }

    private void release() { if (wakeLock.isHeld()) wakeLock.release(); }
}
