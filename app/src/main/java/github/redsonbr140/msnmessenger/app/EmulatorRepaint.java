package github.redsonbr140.msnmessenger.app;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;

/**
 * Today's Android emulator loses the first drawing of every window on Android 2.x, also in Android's own apps: only parts that
 * change later appear. This redraws all windows of the app a few times a second. It does nothing on real phones.
 */
final class EmulatorRepaint {
    private static final int INTERVAL = 300;

    private EmulatorRepaint() { }

    static void start() {
        if (Build.VERSION.SDK_INT >= 11 || !Build.HARDWARE.equals("ranchu") && !Build.HARDWARE.equals("goldfish")) return;
        try {
            Class<?> type = Class.forName("android.view.WindowManagerImpl");
            Object windows = type.getMethod("getDefault").invoke(null);
            Field roots = type.getDeclaredField("mViews");
            roots.setAccessible(true);
            Handler handler = new Handler(Looper.getMainLooper());
            handler.post(new Runnable() {
                @Override public void run() {
                    try {
                        View[] views = (View[]) roots.get(windows);
                        if (views != null) for (View v : views) v.invalidate();
                    } catch (IllegalAccessException e) { return; }
                    handler.postDelayed(this, INTERVAL);
                }
            });
        } catch (Exception e) { Log.w("EmulatorRepaint", e); }
    }
}
