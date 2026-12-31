package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.widget.EditText;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Asks for the app lock's password, on top of whichever screen was about to appear. */
public class LockActivity extends BaseActivity {
    private final Handler handler = new Handler();
    private final Runnable refresh = this::refresh;
    private EditText password;
    private TextView problem;
    private boolean checking, waiting;

    static Intent intent(Context context) {
        return new Intent(context, LockActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Override protected boolean behindLock() { return false; }
    @Override public boolean canPrompt() { return false; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.lock);
        column(R.id.lock_form);
        password = (EditText) findViewById(R.id.lock_password);
        problem = (TextView) findViewById(R.id.lock_problem);
        password.setOnEditorActionListener((v, action, event) -> { unlock(); return true; });
        findViewById(R.id.lock_open).setOnClickListener(v -> unlock());
        findViewById(R.id.lock_forgotten).setOnClickListener(v -> forgotten());
    }

    @Override protected void onResume() {
        super.onResume();
        if (AppLock.isLocked()) refresh(); else leave();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refresh);
        password.setText("");
        super.onPause();
    }

    /** Leaves the app; the screen behind stays covered. */
    @Override public void onBackPressed() { moveTaskToBack(true); }

    private void unlock() {
        String typed = password.getText().toString();
        if (checking || typed.length() == 0 || AppLock.waitSeconds() > 0) return;
        checking = true;
        problem.setText(R.string.lock_checking);
        refresh();
        AppLock.tryPassword(typed, main((ok, error) -> {
            checking = false;
            if (ok) { hideKeyboard(password); leave(); return; }
            password.setText("");
            problem.setText(R.string.lock_wrong);
            refresh();
        }));
    }

    /** Counts down while wrong attempts hold up the next one. */
    private void refresh() {
        handler.removeCallbacks(refresh);
        int wait = checking ? 0 : AppLock.waitSeconds();
        findViewById(R.id.lock_open).setEnabled(!checking && wait == 0);
        if (wait > 0) {
            problem.setText(getString(R.string.lock_wait, wait));
            handler.postDelayed(refresh, 1000);
        } else if (waiting) problem.setText("");
        waiting = wait > 0;
    }

    private void forgotten() {
        new MsnDialog(this, R.string.lock_forgotten, R.drawable.pop_icon_about).message(R.string.lock_forgotten_text)
                .positive(R.string.lock_forgotten_do, () -> {
                    AppLock.erase();
                    MainActivity.showTab(this, MainActivity.CONTACTS);
                    finish();
                }).negative(R.string.cancel, null).show();
    }

    private void leave() {
        if (isTaskRoot()) startActivity(new Intent(this, SplashActivity.class));
        finish();
    }

    @Override protected void applyNightMode(boolean night) {
        background(night ? R.drawable.loadingbg1_night : R.drawable.loadingbg1, R.id.lock_body);
        background(night ? R.drawable.edittext_style_night : R.drawable.edittext_style, R.id.lock_password);
        background(night ? R.drawable.btn2_style_night : R.drawable.btn2_style, R.id.lock_open);
        if (night) findViewById(R.id.lock_title).setBackgroundColor(Color.BLACK); else background(R.drawable.title, R.id.lock_title);
        textColor(night ? Color.WHITE : Color.BLACK, R.id.lock_title, R.id.lock_text, R.id.lock_password, R.id.lock_problem, R.id.lock_open, R.id.lock_forgotten);
    }
}
