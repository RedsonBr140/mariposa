package github.redsonbr140.msnmessenger.compat;

/** Classes here may use APIs newer than Android 2.3.3; guard every call by SDK level. */
public final class Compat {
    private Compat() { }

    public static boolean atLeast(int api) { return android.os.Build.VERSION.SDK_INT >= api; }
}
