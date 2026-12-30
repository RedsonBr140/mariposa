package github.redsonbr140.msnmessenger.online;

import android.content.Context;
import android.content.Intent;

import github.redsonbr140.msnmessenger.compat.ApkInstaller;
import github.redsonbr140.msnmessenger.compat.Compat;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * A published version: {"versionCode": 2, "versionName": "1.1", "notes": "...", "apk": "https://...", "sha256": "...",
 * "modern": {"minSdk": 21, "apk": "https://...", "sha256": "..."}}. The second package is for phones with at least that Android version.
 */
public final class Update {
    /** The downloaded file is not the one that was announced. */
    public static final class Damaged extends IOException {
        Damaged() { super("Checksum mismatch"); }
    }

    static final String FILE = "update.apk";
    private static final String PARTIAL = "update.part";
    private static final long MAX_APK = 64L * 1024 * 1024;

    public final int versionCode;
    public final String versionName, notes, apk, sha256;

    private final String json;

    public Update(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        this.json = json;
        versionCode = o.getInt("versionCode");
        versionName = o.getString("versionName");
        notes = o.optString("notes").replace("\r\n", "\n");
        JSONObject modern = o.optJSONObject("modern");
        JSONObject file = modern != null && Compat.atLeast(modern.getInt("minSdk")) ? modern : o;
        apk = file.getString("apk");
        sha256 = file.getString("sha256").toLowerCase(Locale.US);
        if (!apk.startsWith("https://")) throw new JSONException("apk must be an https address");
        if (!sha256.matches("[0-9a-f]{64}")) throw new JSONException("sha256 must be 64 hexadecimal digits");
    }

    public String toJson() { return json; }

    /** Downloads and verifies the package. Whatever goes wrong, no file is left behind. Blocking. */
    public void download(Context context, Http.Progress progress) throws Exception {
        // A cancelled download may still be stopping.
        synchronized (Update.class) { fetch(context, progress); }
    }

    private void fetch(Context context, Http.Progress progress) throws Exception {
        clean(context);
        boolean complete = false;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            FileOutputStream file = context.openFileOutput(PARTIAL, ApkInstaller.fileMode());
            OutputStream out = new DigestOutputStream(file, digest);
            try {
                Http.download(context, apk, out, MAX_APK, progress);
                file.getFD().sync();
            } finally { out.close(); }
            if (!sha256.equals(hex(digest.digest()))) throw new Damaged();
            if (!context.getFileStreamPath(PARTIAL).renameTo(file(context))) throw new IOException("Cannot store the update");
            complete = true;
        } finally { if (!complete) clean(context); }
    }

    /** Opens the system installer, which asks the user before it changes anything. */
    public static void install(Context context) {
        Intent installer = ApkInstaller.intent(context, file(context));
        installer.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(installer);
    }

    /** Removes a downloaded package and any partial download. */
    static void clean(Context context) {
        context.deleteFile(PARTIAL);
        context.deleteFile(FILE);
    }

    static File file(Context context) { return context.getFileStreamPath(FILE); }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format(Locale.US, "%02x", b));
        return s.toString();
    }
}
