package github.redsonbr140.msnmessenger.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.widget.ImageView;

import github.redsonbr140.msnmessenger.core.Contact;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Display pictures, kept in memory and on disk. Main thread only.
 *
 * The original draws the default figure as part of the status frame behind the picture (icon_*, contact_top_*,
 * contact_status_s_*), so a contact without a picture gets an empty view that lets the frame show through.
 */
public final class Avatars {
    private static final int MAX_SIZE = 192;
    private static final long RETRY_AFTER = 2 * 60 * 1000, LONGEST_WAIT = 60 * 60 * 1000;

    private static final class Entry {
        boolean loaded;
        Bitmap colour, grey;
        /** Digest of the MSNObject this picture belongs to; "" for the copy kept by the server. */
        String object = "";
        String requestedObject;
        long nextRequest, wait;
    }

    private static final Map<String, Entry> entries = new HashMap<String, Entry>();
    /** Which address each view shows, so late pictures reach the right rows of recycling lists. */
    private static final Map<ImageView, String> views = new WeakHashMap<ImageView, String>();
    private static final ExecutorService disk = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private Avatars() { }

    /** Shows the picture of a contact or of the user, now if cached and otherwise when it arrives. Offline contacts are grey. */
    public static void load(ImageView view, String email) {
        if (email == null) { views.remove(view); view.setImageDrawable(null); return; }
        String key = email.toLowerCase(Locale.US);
        views.put(view, key);
        Entry entry = entry(key);
        show(view, key, entry);
        if (entry.loaded) requestIfStale(key, entry);
    }

    /** Changes the user's own picture, here and on the server. Null removes it. */
    public static void setOwn(byte[] image) {
        App app = App.get();
        store(app.account(), image, "");
        app.msn.setDisplayPicture(image);
        if (image != null) app.msn.storeDisplayPicture(image);
    }

    /** Offers the user's stored picture to the protocol after signing in. */
    static void publishOwn() {
        String account = App.get().account();
        File file = file(account);
        disk.execute(() -> {
            byte[] image = read(file);
            if (image != null) main.post(() -> { if (account.equals(App.get().account())) App.get().msn.setDisplayPicture(image); });
        });
    }

    /** A picture arrived from the network. */
    static void received(String email, byte[] image) {
        if (image == null) return;
        App app = App.get();
        Contact self = app.msn.self(), contact = app.msn.contact(email);
        if (self != null && email.equalsIgnoreCase(self.email)) { receivedOwn(app.account(), image); return; }
        String key = email.toLowerCase(Locale.US), object = contact == null ? "" : digest(contact.msnObject);
        boolean current = object.length() > 0 && contact.msnObject.contains(Base64.encodeToString(sha1(image), Base64.NO_WRAP));
        Entry entry = entry(key);
        // The contact's own answer is newer than the server's copy.
        if (!current && entry.colour != null && object.length() > 0 && object.equals(entry.object)) return;
        store(key, image, current ? object : "");
    }

    /** The server's copy of the user's picture. Used if it changed since we last saw it, so on another device, or if we have none. */
    private static void receivedOwn(String account, byte[] image) {
        File file = file(account), seen = new File(file.getPath() + ".server");
        disk.execute(() -> {
            byte[] before = read(seen), now = hex(sha1(image)).getBytes();
            if (before != null && Arrays.equals(before, now)) return;
            boolean keep = before == null && file.exists();
            write(seen, now);
            if (keep) return;
            main.post(() -> {
                if (!account.equals(App.get().account())) return;
                store(account, image, "");
                App.get().msn.setDisplayPicture(image);
            });
        });
    }

    private static Entry entry(String key) {
        Entry entry = entries.get(key);
        if (entry != null) return entry;
        Entry created = new Entry();
        entries.put(key, created);
        File file = file(key);
        disk.execute(() -> {
            byte[] image = read(file), object = read(objectFile(file));
            Bitmap bitmap = image == null ? null : decode(image);
            main.post(() -> {
                if (created.loaded) return;   // a newer picture came first
                created.loaded = true;
                created.colour = bitmap;
                created.object = object == null ? "" : new String(object);
                refresh(key, created);
            });
        });
        return created;
    }

    private static void store(String key, byte[] image, String object) {
        Entry entry = entry(key);
        File file = file(key);
        disk.execute(() -> {
            Bitmap bitmap = image == null ? null : decode(image);
            if (bitmap == null) { file.delete(); objectFile(file).delete(); }
            else { write(file, image); write(objectFile(file), object.getBytes()); }
            main.post(() -> {
                entry.loaded = true;
                entry.colour = bitmap;
                entry.grey = null;
                entry.object = object;
                refresh(key, entry);
            });
        });
    }

    private static void refresh(String key, Entry entry) {
        boolean wanted = false;
        for (Map.Entry<ImageView, String> view : new HashMap<ImageView, String>(views).entrySet())
            if (key.equals(view.getValue())) { show(view.getKey(), key, entry); wanted = true; }
        if (wanted) requestIfStale(key, entry);
    }

    private static void show(ImageView view, String key, Entry entry) {
        if (entry.colour == null) { view.setImageDrawable(null); return; }
        App app = App.get();
        Contact contact = key.equals(app.account()) ? null : app.msn.contact(key);
        if (contact == null || contact.isOnline()) { view.setImageBitmap(entry.colour); return; }
        if (entry.grey == null) entry.grey = desaturate(entry.colour);
        view.setImageBitmap(entry.grey);
    }

    private static void requestIfStale(String key, Entry entry) {
        App app = App.get();
        if (app.prefs.is(Prefs.KEEP_AVATARS, false) || !app.msn.isSignedIn() || key.equals(app.account())) return;
        Contact contact = app.msn.contact(key);
        if (contact == null) return;
        // An offline contact, or one that offers no picture, may still have one on the server.
        String object = contact.isOnline() && contact.msnObject != null ? digest(contact.msnObject) : "";
        if (object.length() == 0 && entry.colour != null && entry.object.length() > 0) return;
        if (object.length() > 0 && object.equals(entry.object) && entry.colour != null) return;
        long now = SystemClock.elapsedRealtime();
        if (!object.equals(entry.requestedObject)) entry.wait = RETRY_AFTER;
        else if (now < entry.nextRequest) return;
        else entry.wait = Math.min(entry.wait * 2, LONGEST_WAIT);
        entry.requestedObject = object;
        entry.nextRequest = now + entry.wait;
        app.msn.requestDisplayPicture(key);
        // Tries again while the contact stays on screen.
        main.postDelayed(() -> refresh(key, entry), entry.wait + 1000);
    }

    /** Decodes at no more than twice MAX_SIZE; null if it is not an image. */
    private static Bitmap decode(byte[] image) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(image, 0, image.length, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= MAX_SIZE) options.inSampleSize *= 2;
        return BitmapFactory.decodeByteArray(image, 0, image.length, options);
    }

    private static Bitmap desaturate(Bitmap colour) {
        Bitmap grey = Bitmap.createBitmap(colour.getWidth(), colour.getHeight(), Bitmap.Config.ARGB_8888);
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(0);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(matrix));
        new Canvas(grey).drawBitmap(colour, 0, 0, paint);
        return grey;
    }

    private static File file(String key) { return new File(new File(App.get().getFilesDir(), "avatars"), digest(key)); }
    private static File objectFile(File picture) { return new File(picture.getPath() + ".object"); }

    private static String digest(String text) {
        return text == null ? "" : hex(sha1(text.getBytes()));
    }

    private static String hex(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (byte b : data) out.append(String.format(Locale.US, "%02x", b & 0xff));
        return out.toString();
    }

    private static byte[] sha1(byte[] data) {
        try { return MessageDigest.getInstance("SHA-1").digest(data); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static byte[] read(File file) {
        if (!file.exists()) return null;
        try {
            InputStream in = new FileInputStream(file);
            try { return readAll(in); } finally { in.close(); }
        } catch (IOException e) { return null; }
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    private static void write(File file, byte[] data) {
        file.getParentFile().mkdirs();
        try {
            FileOutputStream out = new FileOutputStream(file);
            try { out.write(data); } finally { out.close(); }
        } catch (IOException e) { file.delete(); }
    }
}
