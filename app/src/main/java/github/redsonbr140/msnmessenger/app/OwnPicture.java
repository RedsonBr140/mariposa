package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Turns a photo into a display picture: the middle square, 96 x 96, PNG. */
public final class OwnPicture {
    private static final int SIZE = 96;

    public interface Done { void onDone(boolean ok); }

    private OwnPicture() { }

    /** Works in the background, then sets the picture and answers on the main thread. */
    public static void set(Context context, Uri photo, Done done) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            byte[] picture = null;
            try { picture = prepare(app, photo); }
            catch (IOException e) { /* reported as failure */ }
            catch (SecurityException e) { /* no access to that file */ }
            catch (OutOfMemoryError e) { /* too large for this phone */ }
            byte[] result = picture;
            main.post(() -> {
                if (result != null) Avatars.setOwn(result);
                done.onDone(result != null);
            });
        }, "own picture").start();
    }

    private static byte[] prepare(Context context, Uri photo) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        decode(context, photo, options);
        int side = Math.min(options.outWidth, options.outHeight);
        if (side <= 0) return null;
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (side / (options.inSampleSize * 2) >= SIZE) options.inSampleSize *= 2;
        Bitmap whole = decode(context, photo, options);
        if (whole == null) return null;
        side = Math.min(whole.getWidth(), whole.getHeight());
        Matrix matrix = new Matrix();
        matrix.postScale((float) SIZE / side, (float) SIZE / side);
        matrix.postRotate(rotation(photo));
        Bitmap square = Bitmap.createBitmap(whole, (whole.getWidth() - side) / 2, (whole.getHeight() - side) / 2, side, side, matrix, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        square.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    private static Bitmap decode(Context context, Uri photo, BitmapFactory.Options options) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(photo);
        if (in == null) throw new IOException("Cannot open the photo");
        try { return BitmapFactory.decodeStream(in, null, options); } finally { in.close(); }
    }

    private static int rotation(Uri photo) throws IOException {
        if (!"file".equals(photo.getScheme())) return 0;
        switch (new ExifInterface(photo.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
            case ExifInterface.ORIENTATION_ROTATE_90: return 90;
            case ExifInterface.ORIENTATION_ROTATE_180: return 180;
            case ExifInterface.ORIENTATION_ROTATE_270: return 270;
            default: return 0;
        }
    }
}
