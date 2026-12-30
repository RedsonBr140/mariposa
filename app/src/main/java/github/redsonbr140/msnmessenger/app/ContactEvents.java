package github.redsonbr140.msnmessenger.app;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.ContactWatch;
import github.redsonbr140.msnmessenger.core.ContactWatch.Change;
import github.redsonbr140.msnmessenger.core.ContactWatch.Seen;
import github.redsonbr140.msnmessenger.core.SignInError;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Records what contacts do and passes it to ContactAlerts. ContactWatch decides what counts. Main thread only. */
public final class ContactEvents extends Events.Adapter {
    /** Android may end the process at any time, so who is online is written down this often. */
    private static final long TOUCH_EVERY = 15 * 60 * 1000;

    public final EventStore store;
    /** Runs after something was recorded; for the event history while it is on screen. */
    public Runnable recorded;

    private final App app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final Runnable settle = this::settle, touch = this::touch;
    /** Lives as long as the session, also while it reconnects. */
    private ContactWatch watch;
    private String account;
    private boolean loading;

    ContactEvents(App app) {
        this.app = app;
        store = new EventStore(app);
    }

    @Override public void onSignedIn() {
        if (app.session.state() != Session.State.SIGNED_IN) return;
        if (watch == null || !app.account().equals(account)) begin(app.account());
        watch.connected(now());
        schedule();
    }

    private void begin(String who) {
        ContactWatch w = watch = new ContactWatch();
        account = who;
        loading = true;
        disk.execute(() -> {
            List<String[]> known = store.known(who);
            main.post(() -> {
                if (watch != w) return;
                for (String[] k : known) w.remember(k[0], k[1], k[2]);
                loading = false;
                schedule();
            });
        });
    }

    @Override public void onSignedOut(SignInError error, String detail) {
        if (watch == null) return;
        if (watch.settled()) saw(watch.online());
        watch.disconnected();
        main.removeCallbacks(settle);
        main.removeCallbacks(touch);
        if (!app.session.idle()) return;
        watch = null;
        ContactAlerts.cancelAll(app);
    }

    @Override public void onContactChanged(Contact c) {
        // An event of the connection before this one may still have been waiting.
        if (watch == null || app.msn.contact(c.email) != c) return;
        Seen seen = new Seen(c);
        if (!connected()) return;
        if (!watch.settled()) {
            watch.flood(now());
            schedule();
            return;
        }
        List<Change> changes = watch.changed(seen, now());
        if (changes.isEmpty()) return;
        saw(Collections.singletonList(watch.known(c.email)));
        record(changes);
        ContactAlerts.announce(app, c, changes);
    }

    @Override public void onContactListChanged() {
        if (watch == null || !watch.settled()) return;
        List<Seen> all = everyone();
        if (all != null) watch.listed(all, now());
    }

    private void schedule() {
        main.removeCallbacks(settle);
        if (!loading) main.postDelayed(settle, watch.settlesIn(now()));
    }

    private void settle() {
        if (watch == null || loading || watch.settled()) return;
        if (watch.settlesIn(now()) > 0) { schedule(); return; }
        List<Seen> all = everyone();
        if (all == null) return;
        record(watch.settle(all, now()));
        touch();
    }

    private void touch() {
        saw(watch.online());
        main.removeCallbacks(touch);
        main.postDelayed(touch, TOUCH_EVERY);
    }

    /** Null if the connection has just gone. */
    private List<Seen> everyone() {
        List<Seen> out = new ArrayList<Seen>();
        for (Contact c : app.msn.contacts()) out.add(new Seen(c));
        return connected() ? out : null;
    }

    /** Ask after reading contacts: a lost connection is flagged first, and only then do they all turn offline. */
    private boolean connected() { return app.session.state() == Session.State.SIGNED_IN && app.msn.isSignedIn(); }

    private void saw(List<Seen> people) {
        String who = account;
        long time = System.currentTimeMillis();
        if (!people.isEmpty()) disk.execute(() -> store.saw(who, people, time));
    }

    private void record(List<Change> changes) {
        if (changes.isEmpty()) return;
        String who = account;
        for (Change c : changes) c.time = System.currentTimeMillis();
        disk.execute(() -> {
            store.add(who, changes);
            main.post(() -> { if (recorded != null) recorded.run(); });
        });
    }

    private static long now() { return SystemClock.elapsedRealtime(); }
}
