package github.redsonbr140.msnmessenger.ui.chat;

import android.app.Activity;
import android.app.AlertDialog;
import android.media.MediaRecorder;
import android.os.Handler;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.io.File;
import java.io.IOException;

/** The "Record voice" dialog: Start, Done and Cancel, with a limit of 15 seconds. */
public final class VoiceRecorder {
    public interface Listener { void onRecorded(File clip); }

    private static final int MAX_SECONDS = 15;

    private final Activity activity;
    private final Listener listener;
    private final Handler handler = new Handler();
    private final AlertDialog dialog;
    private final ProgressBar progress;
    private MediaRecorder recorder;
    private File clip;
    private int seconds;

    public VoiceRecorder(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        View body = activity.getLayoutInflater().inflate(R.layout.dialog, null);
        progress = (ProgressBar) body.findViewById(R.id.proBar);
        progress.setMax(MAX_SECONDS);
        body.findViewById(R.id.Button04).setOnClickListener(v -> start());
        body.findViewById(R.id.Button03).setOnClickListener(v -> done());
        body.findViewById(R.id.Button02).setOnClickListener(v -> { cancel(); toast(R.string.have_cancel); });
        dialog = new MsnDialog(activity, R.string.mediarecord, R.drawable.flip).view(body).onCancel(this::cancel).show();
        dialog.setCanceledOnTouchOutside(false);
    }

    private void start() {
        if (clip != null) return;
        if (!ChatFiles.checkCard(activity)) { dialog.dismiss(); return; }
        try {
            clip = File.createTempFile(FileTransfers.VOICE_PREFIX, FileTransfers.VOICE_SUFFIX, ChatFiles.sentDir());
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.RAW_AMR);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
            recorder.setOutputFile(clip.getPath());
            recorder.prepare();
            recorder.start();
        } catch (IOException e) {
            fail();
            return;
        } catch (RuntimeException e) { // the microphone is missing, in use or not permitted
            fail();
            return;
        }
        seconds = 0;
        progress.setProgress(0);
        handler.postDelayed(tick, 1000);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            progress.setProgress(++seconds);
            if (seconds < MAX_SECONDS) handler.postDelayed(this, 1000);
            else if (!stop()) fail();
        }
    };

    private void done() {
        if (clip == null) return;
        if (!stop()) { fail(); return; }
        File result = clip;
        clip = null;
        dialog.dismiss();
        listener.onRecorded(result);
    }

    /** Stops, deletes an unsent recording and closes. Also for when the screen is left; safe to repeat. */
    public void cancel() {
        stop();
        discard();
        dialog.dismiss();
    }

    private void fail() {
        stop();
        discard();
        progress.setProgress(0);
        toast(R.string.chat_record_failed);
    }

    /** False if nothing usable was recorded, which is how MediaRecorder reports a clip that is too short. */
    private boolean stop() {
        handler.removeCallbacks(tick);
        if (recorder == null) return clip != null;
        boolean ok = true;
        try { recorder.stop(); } catch (RuntimeException e) { ok = false; }
        recorder.release();
        recorder = null;
        return ok;
    }

    private void discard() {
        if (clip != null) clip.delete();
        clip = null;
    }

    private void toast(int text) { Toast.makeText(activity, text, Toast.LENGTH_LONG).show(); }
}
