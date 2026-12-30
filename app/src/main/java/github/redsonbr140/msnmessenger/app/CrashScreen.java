package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Process;
import android.util.Log;

import github.redsonbr140.msnmessenger.ui.ErrorActivity;

/** Shows ErrorActivity in a new process after an unexpected error, as the original does. */
final class CrashScreen implements Thread.UncaughtExceptionHandler {
    private static final long LOOP_WINDOW = 15 * 1000;

    private final App app;
    private final SharedPreferences file;
    private final Thread.UncaughtExceptionHandler system;

    private CrashScreen(App app) {
        this.app = app;
        file = app.getSharedPreferences("crash", Context.MODE_PRIVATE);
        system = Thread.getDefaultUncaughtExceptionHandler();
    }

    static void install(App app) { Thread.setDefaultUncaughtExceptionHandler(new CrashScreen(app)); }

    @Override public void uncaughtException(Thread thread, Throwable error) {
        long now = System.currentTimeMillis();
        boolean looping = Math.abs(now - file.getLong("last", 0)) < LOOP_WINDOW;
        file.edit().putLong("last", now).commit();
        // In the background, or when it keeps happening, leave it to Android.
        if (looping || !app.inFront()) { system.uncaughtException(thread, error); return; }
        Log.e("Messenger", "Uncaught exception in " + thread.getName(), error);
        app.startActivity(new Intent(app, ErrorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        Process.killProcess(Process.myPid());
    }
}
