package github.redsonbr140.msnmessenger.compat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** The notifications of the messenger, on every Android version. Sounds are played by MessengerService, not here. */
public final class Notifications {
    public static final int STATUS_ID = 1;
    private static final int MESSAGE_ID = 2, ALERT_ID = 3;
    private static final String STATUS_CHANNEL = "status", MESSAGE_CHANNEL = "messages", ALERT_CHANNEL = "alerts";

    private Notifications() { }

    /** Flags for a PendingIntent whose extras may change. */
    public static int pendingFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Compat.atLeast(23) ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    public static Notification status(Context c, int icon, String title, String text, Intent open) {
        Notification n = build(c, STATUS_CHANNEL, icon, null, title, text, PendingIntent.getActivity(c, STATUS_ID, open, pendingFlags()));
        n.flags |= Notification.FLAG_ONGOING_EVENT | Notification.FLAG_NO_CLEAR;
        return n;
    }

    public static void showStatus(Context c, Notification status) { manager(c).notify(STATUS_ID, status); }

    public static void showMessage(Context c, int icon, String ticker, String title, String text, Intent open) {
        showMessage(c, icon, ticker, title, text, open, false);
    }

    /** quiet: takes the place of the one that is showing without drawing attention again. */
    public static void showMessage(Context c, int icon, String ticker, String title, String text, Intent open, boolean quiet) {
        Notification n = build(c, MESSAGE_CHANNEL, icon, ticker, title, text, PendingIntent.getActivity(c, MESSAGE_ID, open, pendingFlags()));
        n.flags |= Notification.FLAG_AUTO_CANCEL | Notification.FLAG_SHOW_LIGHTS | (quiet ? Notification.FLAG_ONLY_ALERT_ONCE : 0);
        n.ledARGB = 0xff00ff00;
        n.ledOnMS = 500;
        n.ledOffMS = 2000;
        manager(c).notify(MESSAGE_ID, n);
    }

    public static void cancelMessage(Context c) { manager(c).cancel(MESSAGE_ID); }

    /** Something a contact did; one notification for each contact, the newest. */
    public static void showAlert(Context c, String channelName, String email, int icon, String ticker, String title, String text, Intent open) {
        if (Compat.atLeast(26)) {
            NotificationChannel alerts = new NotificationChannel(ALERT_CHANNEL, channelName, NotificationManager.IMPORTANCE_DEFAULT);
            alerts.setSound(null, null);
            manager(c).createNotificationChannel(alerts);
        }
        open.setAction("alert " + email);   // Android tells pending intents apart by this, not by their extras
        Notification n = build(c, ALERT_CHANNEL, icon, ticker, title, text, PendingIntent.getActivity(c, ALERT_ID, open, pendingFlags()));
        n.flags |= Notification.FLAG_AUTO_CANCEL;
        manager(c).notify(email, ALERT_ID, n);
    }

    public static void cancelAlert(Context c, String email) { manager(c).cancel(email, ALERT_ID); }

    @SuppressWarnings("deprecation")
    private static Notification build(Context c, String channel, int icon, String ticker, String title, String text, PendingIntent open) {
        if (!Compat.atLeast(11)) return buildOld(c, icon, ticker, title, text, open);
        Notification.Builder b;
        if (Compat.atLeast(26)) b = new Notification.Builder(c, channel);
        else b = new Notification.Builder(c);
        b.setSmallIcon(icon).setTicker(ticker).setContentTitle(title).setContentText(text).setContentIntent(open)
                .setWhen(System.currentTimeMillis());
        if (!Compat.atLeast(16)) return b.getNotification();
        b.setPriority(channel.equals(STATUS_CHANNEL) ? Notification.PRIORITY_LOW : Notification.PRIORITY_HIGH);
        return b.build();
    }

    /** Android 2.3. The method was removed from the SDK later, so it is called by name. */
    @SuppressWarnings("deprecation")
    private static Notification buildOld(Context c, int icon, String ticker, String title, String text, PendingIntent open) {
        Notification n = new Notification(icon, ticker, System.currentTimeMillis());
        try {
            Notification.class.getMethod("setLatestEventInfo", Context.class, CharSequence.class, CharSequence.class, PendingIntent.class)
                    .invoke(n, c, title, text, open);
        } catch (Exception e) { throw new IllegalStateException(e); }
        return n;
    }

    /** Names the two kinds of notification for the settings of Android 8 and later. Call before showing any. */
    public static void createChannels(Context c, String statusName, String messagesName) {
        if (!Compat.atLeast(26)) return;
        NotificationChannel status = new NotificationChannel(STATUS_CHANNEL, statusName, NotificationManager.IMPORTANCE_LOW);
        status.setShowBadge(false);
        NotificationChannel messages = new NotificationChannel(MESSAGE_CHANNEL, messagesName, NotificationManager.IMPORTANCE_HIGH);
        messages.setSound(null, null);
        messages.enableLights(true);
        manager(c).createNotificationChannel(status);
        manager(c).createNotificationChannel(messages);
    }

    private static NotificationManager manager(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }
}
