package github.redsonbr140.msnmessenger.compat;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;

/** How to hand a package in the private folder to the system installer. */
public final class ApkInstaller {
    public static final String TYPE = "application/vnd.android.package-archive";

    private ApkInstaller() { }

    /** Before Android 7 the installer reads the file itself, so others must be able to read it. */
    @SuppressWarnings("deprecation")
    public static int fileMode() { return Compat.atLeast(24) ? Context.MODE_PRIVATE : Context.MODE_WORLD_READABLE; }

    public static Intent intent(Context context, File apk) {
        Uri uri = Compat.atLeast(24)
                ? Uri.parse("content://" + context.getPackageName() + ".updates/" + apk.getName())
                : Uri.fromFile(apk);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri, TYPE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
