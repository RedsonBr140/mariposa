package github.redsonbr140.msnmessenger.ui;

import android.os.Bundle;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Shown in a new process after a crash. */
public class ErrorActivity extends BaseActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.error);
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(R.string.uncaughtexception)
                .positive(R.string.dialog_str_ensure, this::finish).onCancel(this::finish).show();
    }

    @Override public boolean canPrompt() { return false; }
    @Override protected boolean behindLock() { return false; }
}
