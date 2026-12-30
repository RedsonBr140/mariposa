package github.redsonbr140.msnmessenger.msnp;

/** Diagnostics without personal data: command names and exception types only. */
final class Log {
    static volatile boolean enabled;

    private Log() { }

    static void warn(String what, Throwable e) {
        System.err.println("msnp: " + what + ": " + e.getClass().getSimpleName());
        if (enabled) e.printStackTrace();
    }
}
