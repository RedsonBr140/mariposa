package github.redsonbr140.msnmessenger.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.SystemClock;

import github.redsonbr140.msnmessenger.compat.Alarms;
import github.redsonbr140.msnmessenger.compat.Notifications;
import github.redsonbr140.msnmessenger.core.ActiveStatus;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.StatusPreset;

import java.util.ArrayList;
import java.util.List;

/**
 * Personalized statuses. The list is shared by all accounts on this phone; which one is on, and what to restore after it, is
 * kept for each account. ActiveStatus decides, this class carries it out. Main thread only.
 */
public final class Statuses extends Events.Adapter {
    static final String TIME_UP = "statusTimeUp";
    private static final String PRESETS = "presets", ACTIVE = "active:";
    private static final long SEND_TIME = 10 * 1000;

    private final App app;
    private final SharedPreferences file;
    private final PowerManager.WakeLock wakeLock;
    /** Of the account that is signed in or signing in; null if there is nothing to show or restore. */
    private ActiveStatus state;
    private String account;
    private String givenName = "", givenMessage = "";
    /** When the status ends by itself, in elapsed time, so that setting the clock does not matter. */
    private long endsAt;

    Statuses(App app) {
        this.app = app;
        file = app.getSharedPreferences("statuses", Context.MODE_PRIVATE);
        wakeLock = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "msnmessenger:status");
        wakeLock.setReferenceCounted(false);
    }

    // The list

    public List<StatusPreset> presets() {
        List<StatusPreset> out = new ArrayList<StatusPreset>();
        for (String line : file.getString(PRESETS, "").split("\n")) {
            StatusPreset p = StatusPreset.read(line);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** Adds it, or replaces the one with the same id. If that one is on, the changes show at once. */
    public void save(StatusPreset preset) {
        List<StatusPreset> all = presets();
        int at = 0;
        while (at < all.size() && !all.get(at).id.equals(preset.id)) at++;
        if (at < all.size()) all.set(at, preset); else all.add(preset);
        write(all);
        if (active() != null && active().id.equals(preset.id)) activate(preset);
    }

    public void delete(StatusPreset preset) {
        List<StatusPreset> all = presets();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).id.equals(preset.id)) all.remove(i);
        write(all);
        if (active() != null && active().id.equals(preset.id)) turnOff();
    }

    private void write(List<StatusPreset> all) {
        StringBuilder lines = new StringBuilder();
        for (StatusPreset p : all) lines.append(p.write()).append('\n');
        file.edit().putString(PRESETS, lines.toString()).commit();
    }

    // The one that is on

    /** Null if none is. */
    public StatusPreset active() { return state == null ? null : state.preset(); }

    /** The automatic reply of the active one, or null. */
    String reply() { return active() == null || active().reply.length() == 0 ? null : active().reply; }

    String describe(String presence) { return active() == null || !connected() ? presence : presence + " - " + active().name; }

    /** False while not connected: the name to restore later is not known then. */
    public boolean activate(StatusPreset preset) {
        if (!connected()) return false;
        Contact self = app.msn.self();
        state = ActiveStatus.start(state, preset, app.session.chosenPresence(), text(self.displayName), text(self.personalMessage),
                givenName, givenMessage, System.currentTimeMillis());
        store();
        send();
        app.session.applyPresence(preset.presence);
        schedule();
        return true;
    }

    /** Back to the status, name and message from before. Without a connection the name and message follow at the next sign-in. */
    public void turnOff() {
        if (active() == null) return;
        Presence before = state.before();
        finish();
        app.session.applyPresence(before);
        if (app.msn.self() != null) app.events.onContactChanged(app.msn.self());
    }

    /** Restores the name and message only, because the user has picked another status. */
    void finish() {
        if (active() == null) return;
        notice();
        state.end();
        store();
        Alarms.cancel(app, timeUpIntent());
        send();
    }

    /** The alarm went off. */
    void timeUp() {
        if (state == null || state.left(System.currentTimeMillis()) < 0) return;
        if (SystemClock.elapsedRealtime() < endsAt) { wake(); return; }
        wakeLock.acquire(SEND_TIME);
        turnOff();
    }

    // The user's own changes

    /** The name to edit: without the tag. */
    public String ownName(Contact self) { return active() != null ? state.ownName() : text(self.displayName); }

    /** Returns the name to show, with the tag. */
    String nameEdited(String name) {
        if (state == null) return name;
        state.editName(name);
        store();
        return state.name();
    }

    void messageEdited(String message) {
        if (state == null) return;
        state.editMessage(message);
        store();
    }

    @Override public void onContactChanged(Contact c) { if (state != null && c == app.msn.self() && connected()) notice(); }

    private void notice() {
        if (!connected()) return;
        Contact self = app.msn.self();
        if (!state.noticed(text(self.displayName), text(self.personalMessage))) return;
        store();
        send();
    }

    // The session

    /** Returns the status to sign in with. resumed: the session goes on after the process was ended. */
    Presence signingIn(String email, boolean hidden, boolean resumed) {
        Alarms.cancel(app, timeUpIntent());
        account = email;
        state = ActiveStatus.read(file.getString(ACTIVE + account, ""));
        Presence usual = hidden ? Presence.HIDDEN : Presence.ONLINE;
        if (active() == null) return usual;
        boolean hide = hidden && !resumed;   // the user has just asked to appear offline, which is picking another status
        if (hide || state.left(System.currentTimeMillis()) == 0) {
            state.end();
            store();
            return hide ? usual : state.before();
        }
        schedule();
        return active().presence;
    }

    void signedOut() {
        Alarms.cancel(app, timeUpIntent());
        state = null;
    }

    @Override public void onSignedIn() {
        if (!connected()) return;
        Contact self = app.msn.self();
        givenName = text(self.displayName);
        givenMessage = text(self.personalMessage);
        // It may have changed while the connection was being made.
        if (self.presence != app.session.chosenPresence()) app.msn.setPresence(app.session.chosenPresence());
        if (state == null) return;
        if (state.signedIn(givenName, givenMessage)) {
            state = null;
            file.edit().remove(ACTIVE + account).commit();
            return;
        }
        store();
        send();
    }

    private boolean connected() { return app.session.state() == Session.State.SIGNED_IN && app.msn.isSignedIn() && app.msn.self() != null; }

    private void send() {
        if (!connected()) return;
        Contact self = app.msn.self();
        if (!state.name().equals(self.displayName)) app.msn.setDisplayName(state.name());
        if (!state.message().equals(self.personalMessage)) app.msn.setPersonalMessage(state.message());
    }

    private void store() { file.edit().putString(ACTIVE + account, state.write()).commit(); }

    private void schedule() {
        long left = state.left(System.currentTimeMillis());
        if (left < 0) { Alarms.cancel(app, timeUpIntent()); return; }
        endsAt = SystemClock.elapsedRealtime() + left;
        wake();
    }

    private void wake() { Alarms.wake(app, Math.max(0, endsAt - SystemClock.elapsedRealtime()), timeUpIntent()); }

    private PendingIntent timeUpIntent() {
        return PendingIntent.getService(app, 0, new Intent(app, MessengerService.class).setAction(TIME_UP), Notifications.pendingFlags());
    }

    private static String text(String s) { return s == null ? "" : s; }
}
