package github.redsonbr140.msnmessenger.ui.chat;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;

import java.io.IOException;

/** Plays one voice clip at a time. */
public final class VoicePlayer {
    private final Context context;
    private MediaPlayer player;

    public VoicePlayer(Context context) { this.context = context; }

    public void play(String path) {
        stop();
        MediaPlayer p = new MediaPlayer();
        player = p;
        p.setAudioStreamType(AudioManager.STREAM_MUSIC);
        p.setOnPreparedListener(MediaPlayer::start);
        p.setOnCompletionListener(mp -> { stop(); toast(R.string.play_finish); });
        p.setOnErrorListener((mp, what, extra) -> { stop(); toast(R.string.chat_play_failed); return true; });
        try {
            p.setDataSource(path);
            p.prepareAsync();
        } catch (IOException e) {
            stop();
            toast(R.string.chat_file_missing);
        } catch (RuntimeException e) {
            stop();
            toast(R.string.chat_play_failed);
        }
    }

    /** Safe to call at any time; also releases the player. */
    public void stop() {
        if (player == null) return;
        player.release();
        player = null;
    }

    private void toast(int text) { Toast.makeText(context, text, Toast.LENGTH_LONG).show(); }
}
