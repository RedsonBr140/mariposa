package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

/** Runs blocking work on its own thread and reports to the main thread. */
public final class Background {
    public interface Work<T> { T run() throws Exception; }

    /** Exactly one of the arguments is meaningful: error is null on success. */
    public interface Done<T> { void on(T result, Exception error); }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Background() { }

    /** `done` is skipped once the activity is finishing. */
    public static <T> void run(Activity owner, Work<T> work, Done<T> done) {
        new Thread("online") {
            @Override public void run() {
                T result = null;
                Exception error = null;
                try { result = work.run(); } catch (Exception e) { error = e; }
                final T r = result;
                final Exception x = error;
                MAIN.post(() -> { if (owner == null || !owner.isFinishing()) done.on(r, x); });
            }
        }.start();
    }

    public static void onMain(Runnable r) { MAIN.post(r); }
}
