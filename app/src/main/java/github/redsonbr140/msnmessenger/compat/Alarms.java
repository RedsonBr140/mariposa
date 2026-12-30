package github.redsonbr140.msnmessenger.compat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.SystemClock;

/** One-shot wake-ups that also work in the idle mode of Android 6 and later. */
public final class Alarms {
    private Alarms() { }

    public static void wake(Context context, long delayMillis, PendingIntent action) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        long at = SystemClock.elapsedRealtime() + delayMillis;
        if (Compat.atLeast(23)) alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, action);
        else alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, action);
    }

    public static void cancel(Context context, PendingIntent action) {
        ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).cancel(action);
    }
}
