package github.redsonbr140.msnmessenger.app;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.os.IBinder;
import android.os.SystemClock;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Notifications;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.core.Transfer;
import github.redsonbr140.msnmessenger.ui.ConversationActivity;
import github.redsonbr140.msnmessenger.ui.SplashActivity;
import github.redsonbr140.msnmessenger.ui.Status;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Foreground service that keeps the process alive while signed in. It shows the ongoing status notification, announces
 * messages, plays sounds and tells the session about network changes.
 */
public class MessengerService extends Service {
    static final String RETRY = "retry";
    /** Contacts that were already online are reported right after signing in; that is not them coming online. */
    private static final long QUIET_AFTER_SIGN_IN = 10 * 1000;
    private static final int TICKER_NAME_LENGTH = 6;

    private App app;
    private Integer network;
    private long signedInAt;
    private final Map<String, Boolean> online = new HashMap<String, Boolean>();
    private final Set<String> announcedOffers = new HashSet<String>();

    private final BroadcastReceiver connectivity = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { networkChanged(); }
    };

    private final Events.Adapter events = new Events.Adapter() {
        @Override public void onSignInProgress(SignInStep step) { showStatus(); }
        @Override public void onSignedIn() { signedInAt = SystemClock.elapsedRealtime(); online.clear(); showStatus(); }
        @Override public void onSignedOut(SignInError error, String detail) { showStatus(); }
        @Override public void onContactChanged(Contact contact) { contactChanged(contact); }
        @Override public void onMessage(Message message) { if (message.incoming && message.type != Message.Type.SYSTEM) announce(message); }
        @Override public void onTransfer(Transfer transfer) {
            if (transfer.incoming && transfer.state == Transfer.State.OFFERED && announcedOffers.add(transfer.peer + " " + transfer.id))
                announce(transfer.peer, getString(R.string.shell_file_offer, transfer.fileName));
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        app = App.get();
        Notifications.createChannels(this, getString(R.string.shell_channel_status), getString(R.string.shell_channel_messages));
        startForeground(Notifications.STATUS_ID, status());
        network = app.session.network();
        app.events.add(events);
        registerReceiver(connectivity, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (app.session.idle()) {   // Android restarted us, or a late alarm did
            if (!app.session.restore()) { stopSelf(); return START_NOT_STICKY; }
        } else if (intent != null && RETRY.equals(intent.getAction())) app.session.retry();
        else if (intent != null && Statuses.TIME_UP.equals(intent.getAction())) app.statuses.timeUp();
        else showStatus();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        app.events.remove(events);
        unregisterReceiver(connectivity);
        stopForeground(true);
        super.onDestroy();
    }

    private void networkChanged() {
        Integer before = network;
        network = app.session.network();
        if (network == null) { if (before != null) app.session.networkGone(false); }
        else if (before != null && !before.equals(network)) app.session.networkGone(true);
        else app.session.networkBack();
        showStatus();
    }

    private android.app.Notification status() {
        Session session = app.session;
        boolean connected = session.state() == Session.State.SIGNED_IN;
        String title = getString(connected ? R.string.foregroundservice_clientrunning : R.string.foregroundservice_clientNotrunning)
                + (session.email() == null ? "" : "(" + session.email() + ")");
        Intent open = new Intent(this, SplashActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return Notifications.status(this, Status.showsOffline(session.presence()) ? R.drawable.msn_offline : R.drawable.msn,
                title, app.statuses.describe(getString(Status.text(session.presence()))), open);
    }

    private void showStatus() { if (!app.session.idle()) Notifications.showStatus(this, status()); }

    private void contactChanged(Contact contact) {
        if (contact.email.equals(app.account())) { showStatus(); return; }
        Boolean before = online.put(contact.email, contact.isOnline());
        boolean cameOnline = contact.isOnline() && (before == null || !before);
        if (cameOnline && SystemClock.elapsedRealtime() - signedInAt > QUIET_AFTER_SIGN_IN
                && app.prefs.is(Prefs.RING_ONLINE, true) && !app.session.silent()) Sounds.play(this, R.raw.upline);
    }

    private void announce(Message message) {
        boolean nudge = message.type == Message.Type.NUDGE;
        if (nudge) Sounds.vibrate(this);
        if (app.prefs.is(Prefs.RING_MESSAGE, true) && !app.session.silent()) Sounds.play(this, nudge ? R.raw.nudge : R.raw.news);
        if (!message.peer.equals(app.visiblePeer)) showMessage(message.peer, nudge ? getString(R.string.shake_coming) : PlusText.plainMessage(message.text));
    }

    private void announce(String peer, String text) {
        if (app.prefs.is(Prefs.RING_MESSAGE, true) && !app.session.silent()) Sounds.play(this, R.raw.news);
        if (!peer.equals(app.visiblePeer)) showMessage(peer, text);
    }

    /** One notification for the newest message; the others are counted on the chats tab. */
    private void showMessage(String peer, String text) {
        Contact contact = app.msn.contact(peer);
        String name = contact == null ? peer : ContactNames.plain(contact);
        String shortName = name.length() > TICKER_NAME_LENGTH ? name.substring(0, TICKER_NAME_LENGTH) + "..." : name;
        app.announcedPeer = peer;
        if (AppLock.announce(peer)) return;   // shown without name and text
        Notifications.showMessage(this, R.drawable.new_messages, shortName + ":" + text, name, text, ConversationActivity.intent(this, peer));
    }
}
