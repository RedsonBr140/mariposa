package github.redsonbr140.msnmessenger.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Vibrator;

import java.io.IOException;

/** The messenger's own sounds. They follow the notification volume and stay quiet when the ringer is off. */
final class Sounds {
    private static final long NUDGE_VIBRATION = 1000;

    private Sounds() { }

    static void play(Context context, int resource) {
        if (ringer(context) != AudioManager.RINGER_MODE_NORMAL) return;
        MediaPlayer player = new MediaPlayer();
        try {
            AssetFileDescriptor file = context.getResources().openRawResourceFd(resource);
            try { player.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength()); } finally { file.close(); }
            player.setAudioStreamType(AudioManager.STREAM_NOTIFICATION);
            player.setOnCompletionListener(p -> p.release());
            player.setOnErrorListener((p, what, extra) -> { p.release(); return true; });
            player.prepare();
            player.start();
        } catch (IOException e) {
            player.release();
        } catch (IllegalStateException e) {
            player.release();
        }
    }

    static void vibrate(Context context) {
        if (ringer(context) != AudioManager.RINGER_MODE_SILENT)
            ((Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(NUDGE_VIBRATION);
    }

    private static int ringer(Context context) { return ((AudioManager) context.getSystemService(Context.AUDIO_SERVICE)).getRingerMode(); }
}
