package github.redsonbr140.msnmessenger.ui;

import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.online.Background;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;
import github.redsonbr140.msnmessenger.online.Update;

import org.json.JSONException;

import java.util.concurrent.atomic.AtomicBoolean;

/** Announces a new version and, if the user agrees, downloads it and opens the system installer. */
public class UpdateDialogActivity extends BaseActivity {
    /** Extra: the published version as JSON, see Update. */
    public static final String UPDATE = "update";

    private Update update;
    private ProgressDialog progress;
    /** Set to stop the download in progress. */
    private AtomicBoolean cancelled;
    private boolean visible, ready;

    @Override protected void onCreate(Bundle state) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(state);
        try {
            update = new Update(getIntent().getStringExtra(UPDATE));
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        setContentView(R.layout.update_dialog);
        ((TextView) findViewById(R.id.uDialog_contentTitle)).setText(getString(R.string.update_found, update.versionName));
        findViewById(R.id.uDialog_loadingProgress).setVisibility(View.GONE);
        TextView notes = (TextView) findViewById(R.id.uDialog_contentText);
        notes.setText(update.notes);
        notes.setVisibility(View.VISIBLE);
        findViewById(R.id.uDialog_Button_Positive).setOnClickListener(v -> download());
        Button later = (Button) findViewById(R.id.uDialog_Button_Negative);
        later.setText(R.string.alert_dialog_cancel);
        later.setOnClickListener(v -> finish());
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (ready) install();
    }

    @Override protected void onPause() {
        visible = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (cancelled != null) cancelled.set(true);
        if (progress != null) progress.dismiss();
        super.onDestroy();
    }

    private void download() {
        AtomicBoolean stop = cancelled = new AtomicBoolean();
        ProgressDialog bar = progress = new ProgressDialog(this);
        bar.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        bar.setMessage(getString(R.string.update_downloading));
        bar.setMax(100);
        bar.setIndeterminate(true);
        bar.setOnCancelListener(d -> stop.set(true));
        bar.show();
        int[] shown = { -1 };
        Context context = getApplicationContext();
        Background.run(this, () -> {
            update.download(context, (done, total) -> {
                int percent = total > 0 ? (int) (done * 100 / total) : -1;
                if (percent != shown[0]) {
                    shown[0] = percent;
                    Background.onMain(() -> { bar.setIndeterminate(false); bar.setProgress(percent); });
                }
                return !stop.get();
            });
            return null;
        }, (nothing, error) -> {
            bar.dismiss();
            if (stop.get()) return;
            if (error != null) Log.w("Update", "Download failed", error);
            if (error instanceof Update.Damaged) say(R.string.update_damaged);
            else if (error != null) say(R.string.update_download_failed);
            else if (visible) install();
            else ready = true;
        });
    }

    private void install() {
        ready = false;
        try {
            Update.install(this);
            finish();
        } catch (ActivityNotFoundException e) {
            say(R.string.update_no_installer);
        }
    }

    private void say(int message) {
        MsnDialog.info(this, getString(message));
    }
}
