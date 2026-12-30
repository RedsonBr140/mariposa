package github.redsonbr140.msnmessenger.ui.chat;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One background thread for the chat screens' disk work, in order of submission. */
public final class Work {
    public interface Job<T> { T run(); }
    public interface Done<T> { void on(T result); }

    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Work() { }

    public static void run(Runnable job) { THREAD.execute(job); }

    /** Runs job in the background and hands its result to done on the main thread. */
    public static <T> void run(Job<T> job, Done<T> done) {
        THREAD.execute(() -> {
            T result = job.run();
            MAIN.post(() -> done.on(result));
        });
    }
}
