package github.redsonbr140.msnmessenger.ui;

import android.content.Intent;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Permissions;
import github.redsonbr140.msnmessenger.ui.chat.ChatFiles;
import github.redsonbr140.msnmessenger.ui.chat.Images;
import github.redsonbr140.msnmessenger.ui.chat.Work;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Takes one photo. Started for a result by the chat and by the Weibo assistant. */
public class ConversationCameraActivity extends BaseActivity implements SurfaceHolder.Callback {
    /** The photo's path is in EXTRA_PATH, its length in "size". */
    public static final int RESULT_PHOTO = 2;
    public static final String EXTRA_PATH = "path";
    /** Longest side of the photo, in pixels, and the picture size asked of the camera. */
    private static final int MAX_SIDE = 1280, CAPTURE_WIDTH = 1600;

    private SurfaceHolder surface;
    private View shutter, review, complete;
    private OrientationEventListener tilt;
    private Camera camera;
    private final Camera.CameraInfo info = new Camera.CameraInfo();
    private boolean surfaceReady, resumed, reviewing, previewing, closing;
    /** Whether the user has decided about the camera, now or earlier. */
    private boolean answered;
    /** Degrees clockwise from the phone's natural position; held as the screen is until a sensor says otherwise. */
    private int held;
    private File photo;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.camera_photo_new);
        shutter = findViewById(R.id.camera_photo_start);
        review = findViewById(R.id.camera_new_linear);
        complete = findViewById(R.id.camera_new_complete);
        shutter.setOnClickListener(v -> shoot());
        complete.setOnClickListener(v -> use());
        findViewById(R.id.camera_new_again).setOnClickListener(v -> again());
        findViewById(R.id.camera_new_cancel).setOnClickListener(v -> finish());
        held = (360 - screenDegrees()) % 360;
        tilt = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int degrees) {
                if (degrees != ORIENTATION_UNKNOWN) held = (degrees + 45) / 90 * 90 % 360;
            }
        };
        surface = ((SurfaceView) findViewById(R.id.camera_new_surfaceView)).getHolder();
        surface.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS); // needed before Android 3
        surface.addCallback(this);
        ask(Permissions.CAMERA, () -> { answered = true; startPreview(); });
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        tilt.enable();
        startPreview();
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        tilt.disable();
        release();
    }

    @Override protected void onDestroy() {
        if (isFinishing() && !closing) discard();
        super.onDestroy();
    }

    @Override public void surfaceCreated(SurfaceHolder holder) { }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { surfaceReady = true; startPreview(); }
    @Override public void surfaceDestroyed(SurfaceHolder holder) { surfaceReady = false; release(); }

    private void startPreview() {
        if (!answered || !resumed || !surfaceReady || reviewing || previewing) return;
        try {
            if (camera == null) {
                camera = open();
                if (camera == null) { unavailable(); return; }
                configure();
            }
            camera.setPreviewDisplay(surface);
            camera.startPreview();
            previewing = true;
        } catch (IOException e) {
            unavailable();
        } catch (RuntimeException e) { // in use by another app, or not permitted
            unavailable();
        }
    }

    /** The back camera, or else whichever there is. Null if there is none. */
    private Camera open() {
        int count = Camera.getNumberOfCameras();
        for (int i = 0; i < count; i++) {
            Camera.getCameraInfo(i, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return Camera.open(i);
        }
        if (count == 0) return null;
        Camera.getCameraInfo(0, info);
        return Camera.open(0);
    }

    private boolean front() { return info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT; }

    private void configure() {
        int screen = screenDegrees();
        camera.setDisplayOrientation(front() ? (360 - (info.orientation + screen) % 360) % 360 : (info.orientation - screen + 360) % 360);
        Camera.Parameters p = camera.getParameters();
        p.setPictureFormat(ImageFormat.JPEG);
        p.setJpegQuality(70);
        List<String> flash = p.getSupportedFlashModes(), focus = p.getSupportedFocusModes();
        if (flash != null && flash.contains(Camera.Parameters.FLASH_MODE_OFF)) p.setFlashMode(Camera.Parameters.FLASH_MODE_OFF);
        if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_AUTO)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
        Camera.Size size = pictureSize(p.getSupportedPictureSizes());
        if (size != null) p.setPictureSize(size.width, size.height);
        Camera.Size view = previewSize(p.getSupportedPreviewSizes(), size);
        if (view != null) p.setPreviewSize(view.width, view.height);
        try { camera.setParameters(p); } catch (RuntimeException e) { /* the camera's own defaults will do */ }
        fit(camera.getParameters().getPreviewSize());
    }

    /** The largest preview shaped like the photo that is no larger than the screen needs, so that it shows what the photo will. */
    private Camera.Size previewSize(List<Camera.Size> sizes, Camera.Size photo) {
        if (sizes == null || photo == null) return null;
        Camera.Size best = null;
        double shape = (double) photo.width / photo.height, bestOff = 0;
        for (Camera.Size s : sizes) {
            if (s.width > CAPTURE_WIDTH) continue;
            double off = Math.abs((double) s.width / s.height - shape);
            if (best == null || off < bestOff - 0.02 || off < bestOff + 0.02 && s.width > best.width) { best = s; bestOff = off; }
        }
        return best;
    }

    /** Gives the viewfinder the shape of the preview, which would otherwise be stretched over the whole screen. */
    private void fit(Camera.Size preview) {
        if (preview == null) return;
        boolean upright = (info.orientation - screenDegrees() + 360) % 180 != 0;
        int w = upright ? preview.height : preview.width, h = upright ? preview.width : preview.height;
        View finder = findViewById(R.id.camera_new_surfaceView), room = (View) finder.getParent();
        double scale = Math.min((double) room.getWidth() / w, (double) room.getHeight() / h);
        ViewGroup.LayoutParams p = finder.getLayoutParams();
        p.width = (int) Math.round(w * scale);
        p.height = (int) Math.round(h * scale);
        finder.setLayoutParams(p);
    }

    /** The size nearest CAPTURE_WIDTH: full resolution would not fit in the heap of an old phone. */
    private static Camera.Size pictureSize(List<Camera.Size> sizes) {
        Camera.Size best = null;
        if (sizes != null) for (Camera.Size s : sizes)
            if (best == null || Math.abs(s.width - CAPTURE_WIDTH) < Math.abs(best.width - CAPTURE_WIDTH)) best = s;
        return best;
    }

    private int screenDegrees() {
        switch (getWindowManager().getDefaultDisplay().getRotation()) {
            case Surface.ROTATION_90: return 90;
            case Surface.ROTATION_180: return 180;
            case Surface.ROTATION_270: return 270;
            default: return 0;
        }
    }

    private void shoot() {
        if (!previewing) return;
        previewing = false;
        reviewing = true;
        shutter.setVisibility(View.GONE);
        review.setVisibility(View.VISIBLE);
        complete.setEnabled(false);
        try {
            Camera.Parameters p = camera.getParameters();
            p.setRotation(front() ? (info.orientation - held + 360) % 360 : (info.orientation + held) % 360);
            try { camera.setParameters(p); } catch (RuntimeException e) { /* keeps the previous rotation */ }
            if (Camera.Parameters.FOCUS_MODE_AUTO.equals(p.getFocusMode())) camera.autoFocus((ok, c) -> capture());
            else capture();
        } catch (RuntimeException e) {
            failed();
        }
    }

    private void capture() {
        if (camera == null || !reviewing) return;
        try {
            camera.takePicture(null, null, (jpeg, c) -> store(jpeg));
        } catch (RuntimeException e) {
            failed();
        }
    }

    private void store(byte[] jpeg) {
        if (jpeg == null) { failed(); return; }
        Work.run(() -> {
            File f = null;
            try {
                f = File.createTempFile("camera", ".jpg", ChatFiles.sentDir());
                if (Images.savePhoto(jpeg, f, MAX_SIDE)) return f;
            } catch (IOException e) { /* reported below */ }
            if (f != null) f.delete();
            return null;
        }, f -> {
            if (f == null) { failed(); return; }
            if (isFinishing() || !reviewing) { Work.run(() -> { f.delete(); }); return; }
            photo = f;
            complete.setEnabled(true);
        });
    }

    private void failed() {
        if (isFinishing()) return;
        Toast.makeText(this, R.string.chat_photo_failed, Toast.LENGTH_LONG).show();
        again();
    }

    private void again() {
        discard();
        reviewing = false;
        previewing = false;
        shutter.setVisibility(View.VISIBLE);
        review.setVisibility(View.GONE);
        startPreview();
    }

    private void use() {
        if (photo == null) return;
        closing = true;
        setResult(RESULT_PHOTO, new Intent().putExtra(EXTRA_PATH, photo.getPath()).putExtra("size", photo.length()));
        finish();
    }

    private void discard() {
        File old = photo;
        photo = null;
        if (old != null) Work.run(() -> { old.delete(); });
    }

    private void unavailable() {
        release();
        Toast.makeText(this, R.string.chat_camera_unavailable, Toast.LENGTH_LONG).show();
        finish();
    }

    private void release() {
        previewing = false;
        if (camera == null) return;
        camera.release();
        camera = null;
        // Left before the picture arrived: go back to the viewfinder rather than wait for ever.
        if (reviewing && photo == null && !complete.isEnabled()) awaitOrRestart();
    }

    private void awaitOrRestart() {
        reviewing = false;
        shutter.setVisibility(View.VISIBLE);
        review.setVisibility(View.GONE);
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if ((key == KeyEvent.KEYCODE_CAMERA || key == KeyEvent.KEYCODE_DPAD_CENTER) && !reviewing) {
            if (event.getRepeatCount() == 0) shoot();
            return true;
        }
        return super.onKeyDown(key, event);
    }
}
