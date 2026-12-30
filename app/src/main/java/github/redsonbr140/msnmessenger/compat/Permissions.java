package github.redsonbr140.msnmessenger.compat;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;

/** What Android asks the user about while the application runs. Only the package for Android 5 and newer, on Android 6 and newer. */
public final class Permissions {
    public static final String CAMERA = "android.permission.CAMERA", MICROPHONE = "android.permission.RECORD_AUDIO",
            STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE";

    private Permissions() { }

    @TargetApi(23)
    public static boolean has(Context context, String permission) {
        return !Compat.atLeast(23) || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** The activity's onRequestPermissionsResult is called afterwards. Not for activities inside MainActivity. */
    @TargetApi(23)
    public static void request(Activity activity, String permission, int code) {
        if (Compat.atLeast(23)) activity.requestPermissions(new String[] { permission }, code);
    }
}
