package github.redsonbr140.msnmessenger.ui.chat;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Decoding at reduced size, so that photos fit in a small heap. */
public final class Images {
    private static final int CACHED = 24;
    /** Main thread only. */
    private static final Map<String, Bitmap> CACHE = new LinkedHashMap<String, Bitmap>(CACHED, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) { return size() > CACHED; }
    };

    private Images() { }

    /** Neither side exceeds max. Null if the file is not a readable image. */
    private static Bitmap decode(String path, int max) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > max) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        try {
            return BitmapFactory.decodeFile(path, o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** Fills the view from a small in-memory cache, or in the background. */
    static void load(ImageView view, String path, int max) {
        String key = max + ":" + path;
        view.setTag(key);
        Bitmap cached = CACHE.get(key);
        view.setImageBitmap(cached);
        if (cached != null) return;
        Work.run(() -> decode(path, max), bitmap -> {
            if (bitmap == null) return;
            CACHE.put(key, bitmap);
            if (key.equals(view.getTag())) view.setImageBitmap(bitmap);
        });
    }

    /**
     * Writes the camera's JPEG to file, upright and at a sendable size. Cameras may record the rotation only as a tag,
     * which many receivers ignore, so the pixels themselves are turned. Call in the background.
     */
    public static boolean savePhoto(byte[] jpeg, File file, int max) {
        try {
            write(file, out -> { out.write(jpeg); return true; });
            int turn = rotation(file.getPath());
            Bitmap b = decode(file.getPath(), max);
            if (b == null) return false;
            if (turn != 0) {
                Matrix m = new Matrix();
                m.postRotate(turn);
                Bitmap upright = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (upright != b) b.recycle();
                b = upright;
            }
            Bitmap result = b;
            boolean ok = write(file, out -> result.compress(Bitmap.CompressFormat.JPEG, 80, out));
            result.recycle();
            return ok;
        } catch (IOException e) {
            return false;
        } catch (OutOfMemoryError e) {
            return false;
        }
    }

    private static int rotation(String path) throws IOException {
        int o = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        return o == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
    }

    private interface Body { boolean write(OutputStream out) throws IOException; }

    private static boolean write(File file, Body body) throws IOException {
        OutputStream out = new FileOutputStream(file);
        try { return body.write(out); } finally { out.close(); }
    }
}
