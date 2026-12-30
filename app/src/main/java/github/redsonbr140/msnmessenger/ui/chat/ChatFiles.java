package github.redsonbr140.msnmessenger.ui.chat;

import github.redsonbr140.msnmessenger.compat.Permissions;
import github.redsonbr140.msnmessenger.compat.Compat;
import github.redsonbr140.msnmessenger.app.App;
import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/** Where chat files live, how they are named, and opening them in other apps. */
public final class ChatFiles {
    /** The original's limit for one file. */
    public static final long MAX_SIZE = 2 * 1000 * 1000;
    private static final long MIN_FREE = 100 * 1024;
    private static final int MAX_NAME = 100;

    private ChatFiles() { }

    /** Files received from contacts. */
    public static File receivedDir() { return dir("MSN"); }

    /** Photos and voice clips made here. */
    public static File sentDir() { return dir("MSN/Sent"); }

    /** Without the permission for the storage card, in the application's own folder on it, which needs none. */
    private static File dir(String name) {
        Context c = App.get();
        File own = Permissions.has(c, Permissions.STORAGE) ? null : c.getExternalFilesDir(null);
        File d = new File(own != null ? own : Environment.getExternalStorageDirectory(), name);
        d.mkdirs();
        return d;
    }

    /** Every folder that files may have been stored in, whatever was permitted at the time. */
    public static List<File> folders() {
        List<File> out = new ArrayList<File>();
        out.add(new File(Environment.getExternalStorageDirectory(), "MSN"));
        File own = Compat.atLeast(23) ? App.get().getExternalFilesDir(null) : null;
        if (own != null) out.add(new File(own, "MSN"));
        return out;
    }

    public static boolean mounted() { return Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()); }

    /** Tells the user and returns false when there is no storage card. */
    public static boolean checkCard(Activity a) {
        if (mounted()) return true;
        Toast.makeText(a, R.string.check_sd, Toast.LENGTH_LONG).show();
        return false;
    }

    /** As checkCard, and also requires some free space, for photos and recordings. */
    public static boolean checkSpace(Activity a) {
        if (!mounted()) { MsnDialog.info(a, a.getString(R.string.nosdcarderror)); return false; }
        if (free() >= MIN_FREE) return true;
        MsnDialog.info(a, a.getString(R.string.dcardnoengouthspaceerror));
        return false;
    }

    /** Bytes left on the storage card, 0 without one. */
    static long free() {
        if (!mounted()) return 0;
        StatFs fs = new StatFs(Environment.getExternalStorageDirectory().getPath());
        return (long) fs.getAvailableBlocks() * fs.getBlockSize();
    }

    /** Reduces a name chosen by someone else to a plain, harmless file name. */
    public static String safeName(String name) {
        String s = name == null ? "" : name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int type = Character.getType(c);
            // FORMAT covers the direction overrides used to disguise an extension.
            if (type == Character.CONTROL || type == Character.FORMAT) continue;
            out.append("/\\:*?\"<>|".indexOf(c) >= 0 ? '_' : c);
        }
        s = out.toString().trim();
        while (s.startsWith(".")) s = s.substring(1);
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        if (s.length() > MAX_NAME) {
            String ext = extension(s);
            if (ext.length() > 10) ext = "";
            s = s.substring(0, MAX_NAME - ext.length()) + ext;
        }
        return s.length() == 0 ? "file" : s;
    }

    /** Creates a new empty file, adding " (2)" and so on rather than touching an existing one. */
    public static File create(File dir, String name) throws IOException {
        String safe = safeName(name), ext = extension(safe), base = safe.substring(0, safe.length() - ext.length());
        for (int n = 1; n < 10000; n++) {
            File f = new File(dir, n == 1 ? safe : base + " (" + n + ")" + ext);
            if (f.createNewFile()) return f;
        }
        throw new IOException("No free name");
    }

    /** Lower-case, with the dot, or "". */
    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot).toLowerCase(Locale.US);
    }

    public static boolean isImage(String name) {
        String e = extension(name);
        return e.equals(".jpg") || e.equals(".jpeg") || e.equals(".png") || e.equals(".gif") || e.equals(".bmp");
    }

    /** Row icon used by the file lists. */
    public static int icon(String name, boolean directory) {
        String e = extension(name);
        if (directory) return R.drawable.directory;
        if (e.equals(".amr") || e.equals(".mp3") || e.equals(".wma")) return R.drawable.amr;
        if (e.equals(".apk")) return R.drawable.apk;
        if (e.equals(".mp4") || e.equals(".3gp")) return R.drawable.film;
        if (e.equals(".png") || e.equals(".jpeg") || e.equals(".jpg")) return R.drawable.image;
        if (e.equals(".txt")) return R.drawable.text;
        return R.drawable.noreading;
    }

    /** Opens a file in whichever app handles its type. */
    public static void open(Activity a, String path) {
        File f = path == null ? null : new File(path);
        if (f == null || !f.exists()) { Toast.makeText(a, R.string.chat_file_missing, Toast.LENGTH_LONG).show(); return; }
        // Applications made for Android 7 or newer may not hand out plain paths.
        Uri uri = Compat.atLeast(24) ? ChatFileProvider.uri(a.getPackageName(), f) : Uri.fromFile(f);
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType(f.getName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, R.string.chat_no_app, Toast.LENGTH_LONG).show();
        }
    }

    static String mimeType(String name) {
        String e = extension(name);
        if (e.length() == 0) return "*/*";
        if (e.equals(".amr")) return "audio/*";
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e.substring(1));
        return type != null ? type : e.equals(".log") || e.equals(".java") || e.equals(".c") ? "text/plain" : "*/*";
    }

    private static void copy(File from, File to) throws IOException {
        InputStream in = new FileInputStream(from);
        try {
            OutputStream out = new FileOutputStream(to);
            try {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            } finally { out.close(); }
        } finally { in.close(); }
    }

    /** Copies a file to dir under a new name. False if it could not be written. */
    public static boolean saveCopy(String from, File dir, String name) {
        File to = null;
        try {
            to = create(dir, name);
            copy(new File(from), to);
            return true;
        } catch (IOException e) {
            if (to != null) to.delete();
            return false;
        }
    }
}
